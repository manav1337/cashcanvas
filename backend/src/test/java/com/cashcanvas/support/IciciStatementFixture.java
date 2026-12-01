package com.cashcanvas.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.mock.web.MockMultipartFile;

/**
 * Builds SYNTHETIC ICICI "Detailed Statement" .xls files with the same layout as the real export:
 * empty column A, 12 junk rows, header on Excel row 13, every value stored as text, dates with commas,
 * long remarks wrapped into a remarks-only row, and the bank's legend as a footer.
 * All names, numbers and amounts are fake.
 */
public final class IciciStatementFixture {

    public static final String ACCOUNT_LAST4 = "4321";
    /** Excel row number of the first transaction (header is row 13). */
    public static final int FIRST_TXN_ROW = 14;

    private final List<String[]> txnRows = new ArrayList<>();
    private int serial = 0;

    public static IciciStatementFixture builder() {
        return new IciciStatementFixture();
    }

    public IciciStatementFixture debit(String date, String remarks, String amount, String balance) {
        return row(date, remarks, amount, "0.00", balance);
    }

    public IciciStatementFixture credit(String date, String remarks, String amount, String balance) {
        return row(date, remarks, "0.00", amount, balance);
    }

    /** A remarks-only row, exactly like ICICI writes the overflow of a long remark. */
    public IciciStatementFixture wrappedRemarks(String continuation) {
        txnRows.add(new String[] {"", "", "", "", continuation, "", "", ""});
        return this;
    }

    /** Any values (used to build deliberately broken rows). */
    public IciciStatementFixture row(String date, String remarks, String withdrawal, String deposit, String balance) {
        serial++;
        txnRows.add(new String[] {String.valueOf(serial), date, date, "", remarks, withdrawal, deposit, balance});
        return this;
    }

    public byte[] toXlsBytes() {
        try (HSSFWorkbook workbook = new HSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("OpTransactionHistory");
            int r = 1; // row 0 is empty in the real export
            put(sheet, r++, "DETAILED STATEMENT");
            put(sheet, r++, "Search");
            put(sheet, r++, "Account Number", "", "00000000" + ACCOUNT_LAST4 + " ( INR )  - DEMO USER");
            put(sheet, r++, "Transaction Date from", "", "01,11,2026", "to", "30,11,2026");
            put(sheet, r++, "Transaction Period", "", "NA");
            put(sheet, r++, "Advanced Search");
            put(sheet, r++, "Amount from", "", "NA", "to", "NA");
            put(sheet, r++, "Cheque number from", "", "NA", "to", "NA");
            put(sheet, r++, "Transaction remarks", "", "NA");
            put(sheet, r++, "Transaction type", "", "ALL");
            put(sheet, r++, "Transactions List - DEMO USER - 00000000" + ACCOUNT_LAST4);
            put(sheet, r++, "S No.", "Value Date", "Transaction Date", "Cheque Number", "Transaction Remarks",
                    "Withdrawal Amount(INR)", "Deposit Amount(INR)", "Balance(INR)");
            for (String[] values : txnRows) {
                put(sheet, r++, values);
            }
            r += 2;
            put(sheet, r++, "Legends Used in Account Statement");
            put(sheet, r++, "1. INFT - Internal Fund Transfer (Within ICICI Bank)");
            put(sheet, r, "4. NEFT - National Electronics Funds Transfer System (Other Bank Fund transfer)");
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public MockMultipartFile toMultipart(String filename) {
        return new MockMultipartFile("file", filename, "application/vnd.ms-excel", toXlsBytes());
    }

    /** Values start at column B, like the real export. Blank strings leave the cell empty. */
    private static void put(Sheet sheet, int rowIndex, String... values) {
        Row row = sheet.createRow(rowIndex);
        for (int i = 0; i < values.length; i++) {
            if (values[i] != null && !values[i].isEmpty()) {
                row.createCell(i + 1).setCellValue(values[i]);
            }
        }
    }

    // ---- Ready-made statements --------------------------------------------------------------------

    /**
     * 8 transactions. Includes: two identical Rs 10 payments on the same day (differ only by balance),
     * a remark wrapped mid-word, a remark wrapped after a space, ATM, card, salary.
     */
    public static IciciStatementFixture november() {
        return builder()
                .debit("01,11,2026", "UPI/DEMO CAFE/democafe@okaxis/UPI/AXIS BANK/600000000001/ICIdemo001", "120.00", "9880.00")
                .credit("01,11,2026", "CMS/DEMO EMPLOYER PVT.LTD 0000000001", "50000.00", "59880.00")
                .debit("03,11,2026", "UPI/DEMO TEA STALL/9800000001@ybl/UPI/STATE BANK OF I/600000000002/ICIdemo002", "10.00", "59870.00")
                .debit("03,11,2026", "UPI/DEMO TEA STALL/9800000001@ybl/UPI/STATE BANK OF I/600000000002/ICIdemo002", "10.00", "59860.00")
                .debit("05,11,2026", "CAM/40001XYZ/DEMO CITY/05-11-26", "2000.00", "57860.00")
                .debit("07,11,2026", "UPI/DEMO FOODS/demofoods@ok", "349.00", "57511.00")
                .wrappedRemarks("icici/UPI/ICICI BANK/600000000003/ICIdemo003")
                .debit("09,11,2026", "VIN/DEMOSTORE  /600000000004/600000000005/", "799.00", "56712.00")
                .debit("10,11,2026", "UPI/DEMO MART/demomart@okhdfcbank/UPI/HDFC ", "150.00", "56562.00")
                .wrappedRemarks("BANK/600000000006/ICIdemo006");
    }

    /**
     * Overlaps november() by its last 2 transactions (the HDFC one NOT wrapped this time: same text,
     * different wrapping, must still count as a duplicate) and adds 3 new ones.
     */
    public static IciciStatementFixture overlappingLateNovember() {
        return builder()
                .debit("09,11,2026", "VIN/DEMOSTORE  /600000000004/600000000005/", "799.00", "56712.00")
                .debit("10,11,2026", "UPI/DEMO MART/demomart@okhdfcbank/UPI/HDFC BANK/600000000006/ICIdemo006", "150.00", "56562.00")
                .debit("12,11,2026", "UPI/DEMO CAFE/democafe@okaxis/UPI/AXIS BANK/600000000007/ICIdemo007", "89.00", "56473.00")
                .credit("15,11,2026", "00000000" + ACCOUNT_LAST4 + ":Int.Pd:01-08-2026 to 31-10-2026", "45.00", "56518.00")
                .credit("18,11,2026", "UPI/DEMO FRIEND/9800000002@ybl/UPI/KOTAK MAHINDRA/600000000008/ICIdemo008", "500.00", "57018.00");
    }

    /** Rows 14, 15 and 19 are valid; 16 (bad amount), 17 (impossible date) and 18 (no amount) are not. */
    public static IciciStatementFixture withBadRows() {
        return builder()
                .debit("01,11,2026", "UPI/DEMO CAFE/democafe@okaxis/UPI/AXIS BANK/600000000101/ICIdemo101", "120.00", "880.00")
                .debit("02,11,2026", "UPI/DEMO CAFE/democafe@okaxis/UPI/AXIS BANK/600000000102/ICIdemo102", "80.00", "800.00")
                .debit("03,11,2026", "UPI/DEMO CAFE/democafe@okaxis/UPI/AXIS BANK/600000000103/ICIdemo103", "12O.00", "680.00")
                .debit("31,02,2026", "UPI/DEMO CAFE/democafe@okaxis/UPI/AXIS BANK/600000000104/ICIdemo104", "10.00", "670.00")
                .row("05,11,2026", "UPI/DEMO CAFE/democafe@okaxis/UPI/AXIS BANK/600000000105/ICIdemo105", "0.00", "0.00", "670.00")
                .credit("06,11,2026", "UPI/DEMO FRIEND/9800000002@ybl/UPI/KOTAK MAHINDRA/600000000106/ICIdemo106", "330.00", "1000.00");
    }
}
