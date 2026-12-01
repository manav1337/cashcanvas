package com.cashcanvas.transaction.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.cashcanvas.statement.parser.ParsedRow;

/**
 * Fingerprint used to skip transactions that are already stored:
 * <pre>
 *   SHA-256( userId | accountLast4 | txnDate | amount | direction | canonicalNarration | balanceAfter )
 * </pre>
 * The table has UNIQUE(user_id, txn_hash), so the database itself guarantees no duplicates.
 *
 * Why each part is there:
 *  - userId: two users uploading the same statement must both get the rows
 *  - balanceAfter: two identical Rs 10 payments on the same day differ only by the balance after each
 *  - canonicalNarration: the bank's text with case and whitespace normalised. Deliberately NOT the
 *    Day 3 merchant normaliser's output: improving the normaliser later must not change old hashes,
 *    otherwise re-uploading an old statement would insert everything again.
 */
@Component
public class TransactionHasher {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final HexFormat HEX = HexFormat.of();

    public HashedRow hash(long userId, String accountLast4, ParsedRow row) {
        String canonicalNarration = canonicalNarration(row.rawNarration());
        String fingerprint = String.join("|",
                String.valueOf(userId),
                accountLast4 == null ? "" : accountLast4,
                row.txnDate().toString(),
                money(row.amount()),
                row.direction().name(),
                canonicalNarration,
                row.balanceAfter() == null ? "" : money(row.balanceAfter()));
        return new HashedRow(row, canonicalNarration, sha256Hex(fingerprint));
    }

    /** "upi/Demo  Cafe/democafe@okaxis " -> "UPI/DEMO CAFE/DEMOCAFE@OKAXIS" */
    public static String canonicalNarration(String rawNarration) {
        return WHITESPACE.matcher(rawNarration.strip()).replaceAll(" ").toUpperCase(Locale.ROOT);
    }

    /** Always 2 decimals so 120, 120.0 and 120.00 hash the same. */
    private static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String sha256Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HEX.formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", e);
        }
    }
}
