package com.cashcanvas.statement.parser.icici;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.cashcanvas.statement.parser.BankCode;
import com.cashcanvas.statement.parser.ParseResult;
import com.cashcanvas.statement.parser.ParsedRow;
import com.cashcanvas.statement.parser.RowError;
import com.cashcanvas.statement.parser.SheetRow;
import com.cashcanvas.transaction.entity.Direction;

/** Pure unit test on in-memory rows: no files, no Spring. Column A is empty, like the real export. */
class IciciStatementParserTest {

    private static final String[] HEADER = {"", "S No.", "Value Date", "Transaction Date", "Cheque Number",
            "Transaction Remarks", "Withdrawal Amount(INR)", "Deposit Amount(INR)", "Balance(INR)"};

    private final IciciStatementParser parser = new IciciStatementParser();

    @Test
    void recognisesOnlyTheIciciHeader() {
        assertThat(parser.supports(row(13, HEADER))).isTrue();
        assertThat(parser.supports(row(1, "", "Date", "Narration", "Debit", "Credit", "Balance"))).isFalse();
        assertThat(parser.supports(row(1, "", "DETAILED STATEMENT"))).isFalse();
    }

    @Test
    void parsesDebitsCreditsDatesAndBalances() {
        ParseResult result = parse(
                txn(14, "1", "01,11,2026", "02,11,2026", "UPI/DEMO CAFE/democafe@okaxis/UPI/AXIS BANK/600000000001/ICIx", "120.00", "0.00", "9880.00"),
                txn(15, "2", "03/11/2026", "03/11/2026", "CMS/DEMO EMPLOYER PVT.LTD 0000000001", "0.00", "1,250.50", "11130.50"));

        assertThat(result.bank()).isEqualTo(BankCode.ICICI);
        assertThat(result.errors()).isEmpty();
        assertThat(result.rows()).hasSize(2);

        ParsedRow debit = result.rows().get(0);
        assertThat(debit.rowNumber()).isEqualTo(14);
        assertThat(debit.valueDate()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(debit.txnDate()).isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(debit.direction()).isEqualTo(Direction.DEBIT);
        assertThat(debit.amount()).isEqualByComparingTo("120.00");
        assertThat(debit.balanceAfter()).isEqualByComparingTo("9880.00");

        ParsedRow credit = result.rows().get(1);
        assertThat(credit.direction()).isEqualTo(Direction.CREDIT);
        assertThat(credit.amount()).isEqualTo(new BigDecimal("1250.50"));
    }

    @Test
    void rejoinsWrappedRemarksExactly() {
        ParseResult result = parse(
                txn(14, "1", "07,11,2026", "07,11,2026", "UPI/DEMO FOODS/demofoods@ok", "349.00", "0.00", "100.00"),
                remarksOnly(15, "icici/UPI/ICICI BANK/600000000003/ICIx"),
                txn(16, "2", "10,11,2026", "10,11,2026", "UPI/DEMO MART/demomart@okhdfcbank/UPI/HDFC ", "50.00", "0.00", "50.00"),
                remarksOnly(17, "BANK/600000000006/ICIy"));

        assertThat(result.errors()).isEmpty();
        assertThat(result.rows()).extracting(ParsedRow::rawNarration).containsExactly(
                "UPI/DEMO FOODS/demofoods@okicici/UPI/ICICI BANK/600000000003/ICIx", // wrapped mid-word
                "UPI/DEMO MART/demomart@okhdfcbank/UPI/HDFC BANK/600000000006/ICIy"); // space kept
    }

    @Test
    void readsOnlyTheLastFourDigitsOfTheAccountNumber() {
        ParseResult result = parse(txn(14, "1", "01,11,2026", "01,11,2026", "UPI/X", "1.00", "0.00", "1.00"));
        assertThat(result.accountLast4()).isEqualTo("4321");
    }

    @Test
    void stopsAtTheLegendAndSkipsBlankRows() {
        ParseResult result = parse(
                txn(14, "1", "01,11,2026", "01,11,2026", "UPI/X", "1.00", "0.00", "99.00"),
                row(15, "", "", "", ""),
                txn(16, "2", "02,11,2026", "02,11,2026", "UPI/Y", "1.00", "0.00", "98.00"),
                row(18, "", "Legends Used in Account Statement"),
                row(19, "", "1. INFT - Internal Fund Transfer (Within ICICI Bank)"),
                row(20, "", "4. NEFT - National Electronics Funds Transfer System"));

        assertThat(result.rows()).hasSize(2);
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void collectsBadRowsAsRowErrorsWithoutFailingTheFile() {
        ParseResult result = parse(
                txn(14, "1", "01,11,2026", "01,11,2026", "UPI/OK1", "10.00", "0.00", "90.00"),
                txn(15, "2", "31,02,2026", "31,02,2026", "UPI/BADDATE", "10.00", "0.00", "80.00"),
                txn(16, "3", "02,11,2026", "02,11,2026", "UPI/BADAMOUNT", "12O.00", "0.00", "70.00"),
                txn(17, "4", "02,11,2026", "02,11,2026", "UPI/NOAMOUNT", "0.00", "0.00", "70.00"),
                txn(18, "5", "02,11,2026", "02,11,2026", "UPI/BOTH", "5.00", "5.00", "70.00"),
                txn(19, "6", "02,11,2026", "02,11,2026", "", "5.00", "0.00", "65.00"),
                txn(20, "7", "03,11,2026", "03,11,2026", "UPI/OK2", "0.00", "35.00", "100.00"));

        assertThat(result.rows()).extracting(ParsedRow::rawNarration).containsExactly("UPI/OK1", "UPI/OK2");
        assertThat(result.errors()).extracting(RowError::rowNumber).containsExactly(15, 16, 17, 18, 19);
        assertThat(result.totalRows()).isEqualTo(7);
        // Reasons describe the problem but never echo the cell's content.
        assertThat(result.errors()).allSatisfy(e -> assertThat(e.reason()).doesNotContain("UPI/"));
    }

    // ---- helpers ------------------------------------------------------------------------------

    /** Junk rows like the real export + header at index 3 + the given rows. */
    private ParseResult parse(SheetRow... body) {
        List<SheetRow> rows = new ArrayList<>();
        rows.add(row(2, "", "DETAILED STATEMENT"));
        rows.add(row(4, "", "Account Number", "", "000000004321 ( INR )  - DEMO USER"));
        rows.add(row(12, "", "Transactions List - DEMO USER - 000000004321"));
        rows.add(row(13, HEADER));
        rows.addAll(Arrays.asList(body));
        return parser.parse(rows, 3);
    }

    private static SheetRow txn(int rowNumber, String serial, String valueDate, String txnDate, String remarks,
                                String withdrawal, String deposit, String balance) {
        return row(rowNumber, "", serial, valueDate, txnDate, "", remarks, withdrawal, deposit, balance);
    }

    private static SheetRow remarksOnly(int rowNumber, String remarks) {
        return row(rowNumber, "", "", "", "", "", remarks, "", "", "");
    }

    private static SheetRow row(int rowNumber, String... cells) {
        return new SheetRow(rowNumber, List.of(cells));
    }
}
