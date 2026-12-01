package com.cashcanvas.transaction.repository;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

import com.cashcanvas.statement.parser.BankCode;
import com.cashcanvas.statement.parser.ParsedRow;
import com.cashcanvas.transaction.service.HashedRow;

/**
 * Inserts parsed transactions, skipping ones the user already has.
 *
 * 1. Drop rows whose hash appears twice in this same file.
 * 2. Ask MySQL which of the remaining hashes this user already has (IN query, 500 at a time).
 * 3. Batch-insert the rest in ONE transaction (all or nothing).
 * 4. Safety net: if two uploads of the same file race and step 3 hits the UNIQUE(user_id, txn_hash)
 *    constraint, fall back to inserting row by row and count each rejected row as a duplicate.
 *
 * Why not "INSERT IGNORE"? It silently ignores OTHER errors too (e.g. values too long for a column),
 * and MySQL's batch row counts are unreliable, so we couldn't report exact duplicate numbers.
 * Plain JDBC instead of JPA saveAll(): one network round trip per 500 rows instead of one per row.
 */
@Repository
public class TransactionBatchWriter {

    private static final Logger log = LoggerFactory.getLogger(TransactionBatchWriter.class);
    static final int CHUNK_SIZE = 500;

    private static final String INSERT_SQL = """
            INSERT INTO transactions (user_id, upload_id, bank_code, account_last4, txn_date, value_date,
                                      amount, direction, balance_after, raw_narration, normalized_narration,
                                      txn_hash, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String EXISTING_HASHES_SQL = """
            SELECT txn_hash FROM transactions WHERE user_id = :userId AND txn_hash IN (:hashes)
            """;

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedJdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public TransactionBatchWriter(JdbcTemplate jdbcTemplate, NamedParameterJdbcTemplate namedJdbcTemplate,
                                  TransactionTemplate transactionTemplate, Clock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.namedJdbcTemplate = namedJdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    public WriteResult write(long userId, long uploadId, BankCode bank, String accountLast4, List<HashedRow> rows) {
        Map<String, HashedRow> uniqueInFile = new LinkedHashMap<>();
        for (HashedRow row : rows) {
            uniqueInFile.putIfAbsent(row.hash(), row);
        }
        Set<String> alreadyStored = findExistingHashes(userId, new ArrayList<>(uniqueInFile.keySet()));
        List<HashedRow> toInsert = uniqueInFile.values().stream()
                .filter(row -> !alreadyStored.contains(row.hash()))
                .toList();

        int inserted = insert(new InsertContext(userId, uploadId, bank, accountLast4), toInsert);
        return new WriteResult(inserted, rows.size() - inserted);
    }

    private Set<String> findExistingHashes(long userId, List<String> hashes) {
        Set<String> existing = new HashSet<>();
        for (List<String> chunk : chunks(hashes)) {
            MapSqlParameterSource params = new MapSqlParameterSource()
                    .addValue("userId", userId)
                    .addValue("hashes", chunk);
            existing.addAll(namedJdbcTemplate.queryForList(EXISTING_HASHES_SQL, params, String.class));
        }
        return existing;
    }

    private int insert(InsertContext ctx, List<HashedRow> rows) {
        if (rows.isEmpty()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        try {
            transactionTemplate.executeWithoutResult(status -> {
                for (List<HashedRow> chunk : chunks(rows)) {
                    jdbcTemplate.batchUpdate(INSERT_SQL, chunk, chunk.size(), (ps, row) -> bind(ps, ctx, row, now));
                }
            });
            return rows.size();
        } catch (DuplicateKeyException e) {
            log.warn("Concurrent upload inserted some of these rows first; retrying row by row");
            int inserted = 0;
            for (HashedRow row : rows) {
                try {
                    jdbcTemplate.update(INSERT_SQL, ps -> bind(ps, ctx, row, now));
                    inserted++;
                } catch (DuplicateKeyException duplicate) {
                    // stored by the other upload in the meantime: counted as a duplicate
                }
            }
            return inserted;
        }
    }

    private static void bind(PreparedStatement ps, InsertContext ctx, HashedRow hashed, LocalDateTime now)
            throws SQLException {
        ParsedRow row = hashed.row();
        ps.setLong(1, ctx.userId());
        ps.setLong(2, ctx.uploadId());
        ps.setString(3, ctx.bank().name());
        if (ctx.accountLast4() == null) {
            ps.setNull(4, Types.VARCHAR);
        } else {
            ps.setString(4, ctx.accountLast4());
        }
        ps.setObject(5, row.txnDate());
        if (row.valueDate() == null) {
            ps.setNull(6, Types.DATE);
        } else {
            ps.setObject(6, row.valueDate());
        }
        ps.setBigDecimal(7, row.amount());
        ps.setString(8, row.direction().name());
        if (row.balanceAfter() == null) {
            ps.setNull(9, Types.DECIMAL);
        } else {
            ps.setBigDecimal(9, row.balanceAfter());
        }
        ps.setString(10, row.rawNarration());
        ps.setString(11, hashed.canonicalNarration());
        ps.setString(12, hashed.hash());
        ps.setObject(13, now); // UTC wall-clock, same convention Hibernate uses (hibernate.jdbc.time_zone=UTC)
        ps.setObject(14, now);
    }

    private static <T> List<List<T>> chunks(List<T> items) {
        List<List<T>> chunks = new ArrayList<>();
        for (int i = 0; i < items.size(); i += CHUNK_SIZE) {
            chunks.add(items.subList(i, Math.min(i + CHUNK_SIZE, items.size())));
        }
        return chunks;
    }

    private record InsertContext(long userId, long uploadId, BankCode bank, String accountLast4) {
    }
}
