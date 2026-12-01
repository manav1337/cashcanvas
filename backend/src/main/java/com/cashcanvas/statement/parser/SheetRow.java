package com.cashcanvas.statement.parser;

import java.util.List;

/**
 * One row of a statement, whatever the file type (CSV, XLS, XLSX).
 *
 * @param rowNumber 1-based row number as the user sees it in Excel (used in row-level error messages)
 * @param cells     cell text exactly as read: NOT trimmed, because a wrapped narration can end in a
 *                  meaningful space ("ICICI " + "BANK"). Use {@link #cell(int)} for trimmed values.
 */
public record SheetRow(int rowNumber, List<String> cells) {

    public SheetRow {
        cells = List.copyOf(cells);
    }

    /** Untrimmed cell text, or "" if the column doesn't exist in this row. */
    public String raw(int index) {
        return index >= 0 && index < cells.size() ? cells.get(index) : "";
    }

    /** Trimmed cell text, or "". */
    public String cell(int index) {
        return raw(index).strip();
    }

    public boolean isBlank() {
        return cells.stream().allMatch(String::isBlank);
    }

    public long nonBlankCount() {
        return cells.stream().filter(c -> !c.isBlank()).count();
    }

    /** Trimmed non-blank values in column order, e.g. ["Account Number", "000000004321 ( INR )"]. */
    public List<String> nonBlankValues() {
        return cells.stream().filter(c -> !c.isBlank()).map(String::strip).toList();
    }
}
