package com.cashcanvas.statement.parser.icici;

import static com.cashcanvas.statement.parser.ParsingSupport.extractLast4;
import static com.cashcanvas.statement.parser.ParsingSupport.headerIndex;
import static com.cashcanvas.statement.parser.ParsingSupport.normaliseHeader;
import static com.cashcanvas.statement.parser.ParsingSupport.parseAmount;
import static com.cashcanvas.statement.parser.ParsingSupport.parseDayMonthYear;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.cashcanvas.statement.parser.BankCode;
import com.cashcanvas.statement.parser.ParseResult;
import com.cashcanvas.statement.parser.ParsedRow;
import com.cashcanvas.statement.parser.RowError;
import com.cashcanvas.statement.parser.SheetRow;
import com.cashcanvas.statement.parser.StatementParser;
import com.cashcanvas.transaction.entity.Direction;

/**
 * ICICI Bank "Detailed Statement" export (OpTransactionHistory*.xls from net banking).
 *
 * Layout, taken from a real export (values below are synthetic):
 * <pre>
 *  row 1-12  junk: "DETAILED STATEMENT", "Account Number | 000000004321 ( INR ) - NAME", filters...
 *  row 13    S No. | Value Date | Transaction Date | Cheque Number | Transaction Remarks |
 *            Withdrawal Amount(INR) | Deposit Amount(INR) | Balance(INR)
 *  row 14+   1 | 01,11,2026 | 01,11,2026 |  | UPI/DEMO CAFE/democafe@okaxis/... | 120.00 | 0.00 | 9880.00
 *            (a long remark wraps into the next row, which has ONLY the remarks cell filled)
 *  footer    "Legends Used in Account Statement", "1. INFT - Internal Fund Transfer ..."
 * </pre>
 * Quirks handled: column A is empty (columns are found by name, not position); dates use commas;
 * every cell is text; exactly one of withdrawal/deposit is non-zero; rows are oldest-first.
 */
@Component
public class IciciStatementParser implements StatementParser {

    private static final Logger log = LoggerFactory.getLogger(IciciStatementParser.class);

    static final String COL_SERIAL = "s no.";
    static final String COL_VALUE_DATE = "value date";
    static final String COL_TXN_DATE = "transaction date";
    static final String COL_REMARKS = "transaction remarks";
    static final String COL_WITHDRAWAL = "withdrawal amount(inr)";
    static final String COL_DEPOSIT = "deposit amount(inr)";
    static final String COL_BALANCE = "balance(inr)";

    private static final Set<String> REQUIRED_COLUMNS =
            Set.of(COL_SERIAL, COL_TXN_DATE, COL_REMARKS, COL_WITHDRAWAL, COL_DEPOSIT, COL_BALANCE);
    private static final Pattern SERIAL_NUMBER = Pattern.compile("\\d+");
    private static final String ACCOUNT_NUMBER_LABEL = "account number";
    private static final int MAX_NARRATION_LENGTH = 512;

    @Override
    public BankCode bank() {
        return BankCode.ICICI;
    }

    @Override
    public boolean supports(SheetRow headerRow) {
        return headerIndex(headerRow).keySet().containsAll(REQUIRED_COLUMNS);
    }

    @Override
    public ParseResult parse(List<SheetRow> rows, int headerIndex) {
        Columns cols = Columns.from(headerIndex(rows.get(headerIndex)));
        String accountLast4 = findAccountLast4(rows.subList(0, headerIndex));

        List<ParsedRow> parsed = new ArrayList<>();
        List<RowError> errors = new ArrayList<>();
        Pending pending = null;

        for (int i = headerIndex + 1; i < rows.size(); i++) {
            SheetRow row = rows.get(i);
            if (row.isBlank()) {
                continue;
            }
            if (SERIAL_NUMBER.matcher(row.cell(cols.serial())).matches()) {
                finish(pending, cols, parsed, errors);
                pending = new Pending(row, new StringBuilder(row.raw(cols.remarks())));
            } else if (pending != null && isRemarksContinuation(row, cols)) {
                // Raw append, no separator: the wrap point may be mid-word ("demofoods@ok" + "icici")
                // or after a space ("HDFC " + "BANK"). Re-joining raw text restores the original exactly,
                // so the duplicate-check hash doesn't depend on where the bank happened to wrap.
                pending.remarks().append(row.raw(cols.remarks()));
            } else if (supports(row)) {
                continue; // header repeated (e.g. multi-page exports)
            } else {
                break; // end of the table: the legend / footer starts here
            }
        }
        finish(pending, cols, parsed, errors);

        log.info("Parsed ICICI statement: rows={} errors={} accountFound={}",
                parsed.size(), errors.size(), accountLast4 != null);
        return new ParseResult(BankCode.ICICI, accountLast4, parsed, errors);
    }

    private static boolean isRemarksContinuation(SheetRow row, Columns cols) {
        return row.nonBlankCount() == 1 && !row.cell(cols.remarks()).isEmpty();
    }

    /** Validates a collected row. Error messages describe the problem, never the cell content. */
    private static void finish(Pending pending, Columns cols, List<ParsedRow> parsed, List<RowError> errors) {
        if (pending == null) {
            return;
        }
        SheetRow row = pending.row();
        int rowNumber = row.rowNumber();

        Optional<LocalDate> txnDate = parseDayMonthYear(row.cell(cols.txnDate()));
        if (txnDate.isEmpty()) {
            errors.add(new RowError(rowNumber, "Transaction date is missing or not a valid dd/mm/yyyy date"));
            return;
        }
        LocalDate valueDate = cols.valueDate() < 0 ? null : parseDayMonthYear(row.cell(cols.valueDate())).orElse(null);

        Optional<BigDecimal> withdrawal = parseAmount(row.cell(cols.withdrawal()));
        Optional<BigDecimal> deposit = parseAmount(row.cell(cols.deposit()));
        if (withdrawal.isEmpty() || deposit.isEmpty()) {
            errors.add(new RowError(rowNumber, "Withdrawal or deposit amount is not a number"));
            return;
        }
        if (withdrawal.get().signum() < 0 || deposit.get().signum() < 0) {
            errors.add(new RowError(rowNumber, "Withdrawal and deposit amounts must not be negative"));
            return;
        }
        boolean isDebit = withdrawal.get().signum() > 0;
        boolean isCredit = deposit.get().signum() > 0;
        if (isDebit == isCredit) {
            errors.add(new RowError(rowNumber, isDebit
                    ? "Both withdrawal and deposit amounts are set"
                    : "Neither withdrawal nor deposit amount is set"));
            return;
        }

        BigDecimal balance = null;
        String balanceText = row.cell(cols.balance());
        if (!balanceText.isEmpty()) {
            Optional<BigDecimal> parsedBalance = parseAmount(balanceText);
            if (parsedBalance.isEmpty()) {
                errors.add(new RowError(rowNumber, "Balance is not a number"));
                return;
            }
            balance = parsedBalance.get();
        }

        String narration = pending.remarks().toString().strip();
        if (narration.isEmpty()) {
            errors.add(new RowError(rowNumber, "Transaction remarks are empty"));
            return;
        }
        if (narration.length() > MAX_NARRATION_LENGTH) {
            narration = narration.substring(0, MAX_NARRATION_LENGTH);
        }

        parsed.add(new ParsedRow(
                rowNumber,
                txnDate.get(),
                valueDate,
                narration,
                isDebit ? withdrawal.get() : deposit.get(),
                isDebit ? Direction.DEBIT : Direction.CREDIT,
                balance));
    }

    /** Looks for the "Account Number | 000000004321 ( INR ) - NAME" row above the header. */
    private static String findAccountLast4(List<SheetRow> rowsAboveHeader) {
        for (SheetRow row : rowsAboveHeader) {
            List<String> values = row.nonBlankValues();
            if (values.size() >= 2 && normaliseHeader(values.get(0)).equals(ACCOUNT_NUMBER_LABEL)) {
                return extractLast4(values.get(1)).orElse(null);
            }
        }
        return null;
    }

    private record Pending(SheetRow row, StringBuilder remarks) {
    }

    /** Column positions, resolved once from the header row. valueDate is -1 if absent. */
    private record Columns(int serial, int valueDate, int txnDate, int remarks, int withdrawal, int deposit, int balance) {

        static Columns from(Map<String, Integer> index) {
            return new Columns(
                    index.get(COL_SERIAL),
                    index.getOrDefault(COL_VALUE_DATE, -1),
                    index.get(COL_TXN_DATE),
                    index.get(COL_REMARKS),
                    index.get(COL_WITHDRAWAL),
                    index.get(COL_DEPOSIT),
                    index.get(COL_BALANCE));
        }
    }
}
