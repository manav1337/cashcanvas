package com.cashcanvas.statement.parser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small, pure helpers shared by all bank parsers. */
public final class ParsingSupport {

    /** dd/mm/yyyy with any of / , . - as separator. ICICI's XLS export uses commas: "01,11,2026". */
    private static final Pattern DAY_MONTH_YEAR = Pattern.compile("(\\d{1,2})[/,.\\-](\\d{1,2})[/,.\\-](\\d{4})");
    /** Plain decimal with at most 2 decimal places, after thousands separators are removed. */
    private static final Pattern AMOUNT = Pattern.compile("-?\\d+(\\.\\d{1,2})?");
    private static final Pattern DIGIT_RUN = Pattern.compile("\\d{4,}");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private ParsingSupport() {
    }

    /** "  Withdrawal  Amount(INR) " -> "withdrawal amount(inr)" */
    public static String normaliseHeader(String text) {
        return WHITESPACE.matcher(text.strip()).replaceAll(" ").toLowerCase(Locale.ROOT);
    }

    /** Column name (normalised) -> column index, for every non-blank cell of a header row. */
    public static Map<String, Integer> headerIndex(SheetRow headerRow) {
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < headerRow.cells().size(); i++) {
            String name = normaliseHeader(headerRow.raw(i));
            if (!name.isEmpty()) {
                index.putIfAbsent(name, i);
            }
        }
        return index;
    }

    public static Optional<LocalDate> parseDayMonthYear(String text) {
        Matcher m = DAY_MONTH_YEAR.matcher(text.strip());
        if (!m.matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.of(
                    Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1))));
        } catch (DateTimeException e) {
            return Optional.empty(); // e.g. 31/02/2026
        }
    }

    /**
     * "1,250.50" -> 1250.50, "" -> 0.00, "12O.00" -> empty. Always scale 2.
     * Never uses double: money is parsed straight into BigDecimal from text.
     */
    public static Optional<BigDecimal> parseAmount(String text) {
        String cleaned = text.replace(",", "").replace(" ", "").strip();
        if (cleaned.isEmpty()) {
            return Optional.of(BigDecimal.ZERO.setScale(2));
        }
        if (!AMOUNT.matcher(cleaned).matches()) {
            return Optional.empty();
        }
        return Optional.of(new BigDecimal(cleaned).setScale(2, RoundingMode.UNNECESSARY));
    }

    /** "000000004321 ( INR )  - DEMO USER" -> "4321". Only the last 4 digits ever leave this method. */
    public static Optional<String> extractLast4(String text) {
        Matcher m = DIGIT_RUN.matcher(text);
        if (!m.find()) {
            return Optional.empty();
        }
        String digits = m.group();
        return Optional.of(digits.substring(digits.length() - 4));
    }
}
