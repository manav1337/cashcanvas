package com.cashcanvas.statement.parser;

/** The file was readable, but no parser recognised its header row (an unsupported bank or layout). */
public class UnsupportedStatementFormatException extends RuntimeException {

    public UnsupportedStatementFormatException(String message) {
        super(message);
    }
}
