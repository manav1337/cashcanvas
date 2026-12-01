package com.cashcanvas.statement.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import com.cashcanvas.statement.entity.StatementFileType;
import com.cashcanvas.statement.parser.icici.IciciStatementParser;
import com.cashcanvas.transaction.entity.Direction;

/**
 * Checks the parser against YOUR real statement, on your machine only. Skipped unless you point
 * an environment variable at the file, so it never runs in CI and the file is never committed:
 *
 *   CASHCANVAS_REAL_STATEMENT=/path/to/OpTransactionHistory.xls mvn test -Dtest=RealStatementSmokeTest
 *
 * Prints counts only. The running-balance check proves no row was lost, duplicated or mis-signed:
 * each balance must equal the previous balance minus debits plus credits.
 */
@EnabledIfEnvironmentVariable(named = "CASHCANVAS_REAL_STATEMENT", matches = ".+")
class RealStatementSmokeTest {

    @Test
    void realStatementParsesWithoutErrorsAndBalancesChain() {
        Path file = Path.of(System.getenv("CASHCANVAS_REAL_STATEMENT"));
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        StatementFileType type = StatementFileType.fromFilename(name).orElseThrow();

        List<SheetRow> rows = new TabularFileReader().read(file, type);
        ParserRegistry.DetectedStatement detected = new ParserRegistry(List.of(new IciciStatementParser())).detect(rows);
        ParseResult result = detected.parser().parse(rows, detected.headerIndex());

        int chained = 0;
        for (int i = 1; i < result.rows().size(); i++) {
            ParsedRow prev = result.rows().get(i - 1);
            ParsedRow cur = result.rows().get(i);
            BigDecimal signed = cur.direction() == Direction.DEBIT ? cur.amount().negate() : cur.amount();
            if (prev.balanceAfter() != null && cur.balanceAfter() != null
                    && prev.balanceAfter().add(signed).compareTo(cur.balanceAfter()) == 0) {
                chained++;
            }
        }
        System.out.printf("bank=%s rows=%d errors=%d accountFound=%s balanceChain=%d/%d%n",
                result.bank(), result.rows().size(), result.errors().size(), result.accountLast4() != null,
                chained, Math.max(result.rows().size() - 1, 0));

        assertThat(result.errors()).isEmpty();
        assertThat(result.rows()).isNotEmpty();
        assertThat(chained).isEqualTo(result.rows().size() - 1);
    }
}
