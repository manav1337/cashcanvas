package com.cashcanvas.statement.parser;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.cashcanvas.transaction.entity.Direction;

/**
 * One valid transaction, in a bank-independent shape. Every parser produces these.
 *
 * @param rowNumber    Excel row of the transaction (first row, if its narration wrapped)
 * @param valueDate    may be null if the bank doesn't provide it
 * @param rawNarration the bank's description, wrapped lines re-joined, trimmed
 * @param amount       always positive; the sign lives in {@code direction}
 * @param balanceAfter may be null if the bank doesn't provide it
 */
public record ParsedRow(
        int rowNumber,
        LocalDate txnDate,
        LocalDate valueDate,
        String rawNarration,
        BigDecimal amount,
        Direction direction,
        BigDecimal balanceAfter) {
}
