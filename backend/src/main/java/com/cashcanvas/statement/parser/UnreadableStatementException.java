package com.cashcanvas.statement.parser;

/** The file could not be opened as a spreadsheet/CSV (corrupt, password-protected, too many rows). */
public class UnreadableStatementException extends RuntimeException {

    public UnreadableStatementException(String message) {
        super(message);
    }

    public UnreadableStatementException(String message, Throwable cause) {
        super(message, cause);
    }
}
