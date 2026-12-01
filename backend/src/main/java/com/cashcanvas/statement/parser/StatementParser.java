package com.cashcanvas.statement.parser;

import java.util.List;

/**
 * Strategy pattern: one implementation per bank. Spring collects every @Component implementation
 * into ParserRegistry, which asks each one "is this your header row?".
 *
 * Adding a bank = adding one class. Nothing else changes (Open/Closed principle).
 */
public interface StatementParser {

    BankCode bank();

    /** True if this row is this bank's column-header row. Must be cheap and must not throw. */
    boolean supports(SheetRow headerRow);

    /**
     * @param rows        every row of the file, including junk rows above the header
     * @param headerIndex index in {@code rows} of the header row that {@link #supports} accepted
     */
    ParseResult parse(List<SheetRow> rows, int headerIndex);
}
