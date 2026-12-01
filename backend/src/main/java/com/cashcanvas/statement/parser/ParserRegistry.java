package com.cashcanvas.statement.parser;

import java.util.List;

import org.springframework.stereotype.Component;

/**
 * Finds the header row and the parser that owns it. Banks put account details, filters and
 * blank rows above the real table, so we scan the first rows until some parser says "mine".
 */
@Component
public class ParserRegistry {

    static final int MAX_HEADER_SEARCH_ROWS = 50;

    private final List<StatementParser> parsers;

    public ParserRegistry(List<StatementParser> parsers) {
        this.parsers = List.copyOf(parsers);
    }

    public DetectedStatement detect(List<SheetRow> rows) {
        int limit = Math.min(rows.size(), MAX_HEADER_SEARCH_ROWS);
        for (int i = 0; i < limit; i++) {
            SheetRow row = rows.get(i);
            if (row.isBlank()) {
                continue;
            }
            for (StatementParser parser : parsers) {
                if (parser.supports(row)) {
                    return new DetectedStatement(parser, i);
                }
            }
        }
        throw new UnsupportedStatementFormatException(
                "No supported bank header found in the first " + MAX_HEADER_SEARCH_ROWS + " rows");
    }

    public record DetectedStatement(StatementParser parser, int headerIndex) {
    }
}
