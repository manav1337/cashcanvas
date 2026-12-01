package com.cashcanvas.statement;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;

import com.cashcanvas.support.AbstractIntegrationTest;
import com.cashcanvas.support.IciciStatementFixture;
import com.cashcanvas.transaction.entity.BankTransaction;
import com.cashcanvas.transaction.entity.Direction;
import com.cashcanvas.transaction.repository.BankTransactionRepository;
import com.jayway.jsonpath.JsonPath;

/** Full pipeline against real MySQL: upload -> parse -> hash -> insert, including duplicate protection. */
class StatementIngestionIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private BankTransactionRepository transactionRepository;

    @Test
    void iciciStatementIsParsedAndStored() throws Exception {
        String token = registerUser();

        String status = uploadAndAwaitCompletion(token, IciciStatementFixture.november().toMultipart("nov.xls"));

        assertThat(read(status, "$.status")).isEqualTo("DONE");
        assertThat(read(status, "$.bankCode")).isEqualTo("ICICI");
        assertThat(read(status, "$.accountLast4")).isEqualTo(IciciStatementFixture.ACCOUNT_LAST4);
        assertRows(status, 8, 8, 0, 0);

        long jobId = ((Number) JsonPath.read(status, "$.jobId")).longValue();
        List<BankTransaction> stored = transactionRepository.findByUploadIdOrderByTxnDateAscIdAsc(jobId);
        assertThat(stored).hasSize(8);
        BankTransaction salary = stored.get(1);
        assertThat(salary.getDirection()).isEqualTo(Direction.CREDIT);
        assertThat(salary.getAmount()).isEqualByComparingTo("50000.00");
        assertThat(salary.getCategory()).isEqualTo("UNCATEGORISED"); // categorisation arrives on Day 3
        assertThat(stored).extracting(BankTransaction::getRawNarration)
                .contains("UPI/DEMO FOODS/demofoods@okicici/UPI/ICICI BANK/600000000003/ICIdemo003");
    }

    @Test
    void uploadingTheSameStatementTwiceInsertsNothingTheSecondTime() throws Exception {
        String token = registerUser();
        MockMultipartFile november = IciciStatementFixture.november().toMultipart("nov.xls");

        String first = uploadAndAwaitCompletion(token, november);
        String second = uploadAndAwaitCompletion(token, november);

        assertRows(first, 8, 8, 0, 0);
        assertThat(read(second, "$.status")).isEqualTo("DONE");
        assertRows(second, 8, 0, 8, 0);
    }

    @Test
    void overlappingStatementInsertsOnlyTheNewTransactions() throws Exception {
        String token = registerUser();
        uploadAndAwaitCompletion(token, IciciStatementFixture.november().toMultipart("nov.xls"));

        String overlap = uploadAndAwaitCompletion(token,
                IciciStatementFixture.overlappingLateNovember().toMultipart("late-nov.xls"));

        // 2 rows already stored (one was wrapped differently in the first file: still a duplicate).
        assertRows(overlap, 5, 3, 2, 0);
    }

    @Test
    void anotherUserUploadingTheSameStatementGetsTheirOwnCopy() throws Exception {
        uploadAndAwaitCompletion(registerUser(), IciciStatementFixture.november().toMultipart("nov.xls"));

        String otherUser = uploadAndAwaitCompletion(registerUser(), IciciStatementFixture.november().toMultipart("nov.xls"));

        assertRows(otherUser, 8, 8, 0, 0);
    }

    @Test
    void badRowsAreReportedWithoutFailingTheFile() throws Exception {
        String status = uploadAndAwaitCompletion(registerUser(),
                IciciStatementFixture.withBadRows().toMultipart("errors.xls"));

        assertThat(read(status, "$.status")).isEqualTo("DONE_WITH_WARNINGS");
        assertRows(status, 6, 3, 0, 3);
        List<Integer> errorRows = JsonPath.read(status, "$.errors[*].rowNumber");
        assertThat(errorRows).containsExactly(16, 17, 18);
    }

    @Test
    void unknownBankFormatFailsTheUploadWithAClearReason() throws Exception {
        MockMultipartFile csv = new MockMultipartFile("file", "other-bank.csv", "text/csv",
                "Date,Narration,Debit,Credit,Balance\n01/11/2026,UPI/DEMO,10.00,,90.00\n".getBytes(StandardCharsets.UTF_8));

        String status = uploadAndAwaitCompletion(registerUser(), csv);

        assertThat(read(status, "$.status")).isEqualTo("FAILED");
        assertThat(read(status, "$.failureReason")).isEqualTo("UNSUPPORTED_FORMAT");
    }

    private static void assertRows(String statusJson, int total, int inserted, int duplicate, int failed) {
        assertThat(List.of(
                JsonPath.<Integer>read(statusJson, "$.rows.total"),
                JsonPath.<Integer>read(statusJson, "$.rows.inserted"),
                JsonPath.<Integer>read(statusJson, "$.rows.duplicate"),
                JsonPath.<Integer>read(statusJson, "$.rows.failed")))
                .as("rows total/inserted/duplicate/failed")
                .containsExactly(total, inserted, duplicate, failed);
    }

    private static String read(String json, String path) {
        return JsonPath.read(json, path);
    }
}
