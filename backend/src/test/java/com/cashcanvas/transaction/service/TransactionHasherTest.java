package com.cashcanvas.transaction.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.cashcanvas.statement.parser.ParsedRow;
import com.cashcanvas.transaction.entity.Direction;

class TransactionHasherTest {

    private final TransactionHasher hasher = new TransactionHasher();

    @Test
    void sameTransactionGivesSameHash() {
        String a = hasher.hash(1L, "4321", row("UPI/DEMO CAFE/x", "120.00", "880.00")).hash();
        String b = hasher.hash(1L, "4321", row("UPI/DEMO CAFE/x", "120.00", "880.00")).hash();

        assertThat(a).isEqualTo(b).hasSize(64).matches("[0-9a-f]+");
    }

    @Test
    void caseAndWhitespaceInNarrationDoNotMatter() {
        String a = hasher.hash(1L, "4321", row("UPI/DEMO CAFE/x", "120.00", "880.00")).hash();
        String b = hasher.hash(1L, "4321", row("  upi/demo   cafe/X ", "120.0", "880")).hash();

        assertThat(a).isEqualTo(b);
    }

    @Test
    void identicalPaymentsOnTheSameDayDifferByBalance() {
        String first = hasher.hash(1L, "4321", row("UPI/DEMO TEA STALL/x", "10.00", "59870.00")).hash();
        String second = hasher.hash(1L, "4321", row("UPI/DEMO TEA STALL/x", "10.00", "59860.00")).hash();

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void sameStatementForDifferentUsersGivesDifferentHashes() {
        assertThat(hasher.hash(1L, "4321", row("UPI/X", "1.00", "1.00")).hash())
                .isNotEqualTo(hasher.hash(2L, "4321", row("UPI/X", "1.00", "1.00")).hash());
    }

    @Test
    void canonicalNarrationIsUppercaseWithSingleSpaces() {
        assertThat(TransactionHasher.canonicalNarration("  upi/Demo \t Cafe/democafe@okaxis "))
                .isEqualTo("UPI/DEMO CAFE/DEMOCAFE@OKAXIS");
    }

    private static ParsedRow row(String narration, String amount, String balance) {
        return new ParsedRow(14, LocalDate.of(2026, 11, 3), null, narration,
                new BigDecimal(amount), Direction.DEBIT, new BigDecimal(balance));
    }
}
