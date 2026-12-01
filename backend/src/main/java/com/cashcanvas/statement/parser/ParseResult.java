package com.cashcanvas.statement.parser;

import java.util.List;

/**
 * Output of parsing one file: valid rows plus row-level errors. A few bad rows never fail the whole file.
 *
 * @param accountLast4 last 4 digits of the account number, or null if the file doesn't show it
 */
public record ParseResult(BankCode bank, String accountLast4, List<ParsedRow> rows, List<RowError> errors) {

    public ParseResult {
        rows = List.copyOf(rows);
        errors = List.copyOf(errors);
    }

    public int totalRows() {
        return rows.size() + errors.size();
    }
}
