package com.cashcanvas.statement.ingestion;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import com.cashcanvas.statement.config.IngestionExecutorConfig;
import com.cashcanvas.statement.entity.StatementUpload;
import com.cashcanvas.statement.entity.UploadFailureReason;
import com.cashcanvas.statement.entity.UploadStatus;
import com.cashcanvas.statement.parser.ParseResult;
import com.cashcanvas.statement.parser.ParserRegistry;
import com.cashcanvas.statement.parser.RowError;
import com.cashcanvas.statement.parser.SheetRow;
import com.cashcanvas.statement.parser.TabularFileReader;
import com.cashcanvas.statement.parser.UnreadableStatementException;
import com.cashcanvas.statement.parser.UnsupportedStatementFormatException;
import com.cashcanvas.statement.repository.StatementUploadRepository;
import com.cashcanvas.statement.service.TempFileStore;
import com.cashcanvas.transaction.repository.TransactionBatchWriter;
import com.cashcanvas.transaction.repository.WriteResult;
import com.cashcanvas.transaction.service.HashedRow;
import com.cashcanvas.transaction.service.TransactionHasher;

/**
 * Processes one upload on the bounded ingestion pool:
 * <pre>
 *   read file -> find header + parser -> parse rows -> hash -> insert new rows -> DONE
 * </pre>
 * Calling {@link #process(long)} through the Spring proxy only *submits* the job. If the pool and
 * queue are full, the proxy throws TaskRejectedException synchronously to the caller, which is how
 * StatementUploadService returns 429.
 *
 * Each status change is saved in its own short transaction, so the GET /statements/{id} poller sees
 * progress live. The temp file is always deleted in finally, whatever the outcome.
 * Logs contain counts only: never narrations, amounts or account numbers.
 */
@Component
public class IngestionWorker {

    private static final Logger log = LoggerFactory.getLogger(IngestionWorker.class);
    private static final String MDC_UPLOAD_ID = "uploadId";
    /** Row errors stored in error_summary. Counts stay exact; only the detailed list is capped. */
    static final int MAX_STORED_ROW_ERRORS = 100;

    private final StatementUploadRepository uploadRepository;
    private final TempFileStore tempFileStore;
    private final TabularFileReader fileReader;
    private final ParserRegistry parserRegistry;
    private final TransactionHasher hasher;
    private final TransactionBatchWriter batchWriter;
    private final Clock clock;

    public IngestionWorker(StatementUploadRepository uploadRepository, TempFileStore tempFileStore,
                           TabularFileReader fileReader, ParserRegistry parserRegistry,
                           TransactionHasher hasher, TransactionBatchWriter batchWriter, Clock clock) {
        this.uploadRepository = uploadRepository;
        this.tempFileStore = tempFileStore;
        this.fileReader = fileReader;
        this.parserRegistry = parserRegistry;
        this.hasher = hasher;
        this.batchWriter = batchWriter;
        this.clock = clock;
    }

    @Async(IngestionExecutorConfig.INGESTION_EXECUTOR)
    public void process(long uploadId) {
        MDC.put(MDC_UPLOAD_ID, String.valueOf(uploadId));
        String storedFilename = null;
        try {
            StatementUpload upload = uploadRepository.findById(uploadId).orElse(null);
            if (upload == null) {
                log.warn("Upload not found, skipping");
                return;
            }
            storedFilename = upload.getStoredFilename();
            if (upload.getStatus() != UploadStatus.PENDING) {
                log.warn("Upload is {}, not PENDING; skipping", upload.getStatus());
                return;
            }

            upload.markParsing(clock.instant());
            upload = uploadRepository.save(upload);
            log.info("Ingestion started fileType={} sizeBytes={}", upload.getFileType(), upload.getFileSizeBytes());

            if (!tempFileStore.exists(storedFilename)) {
                fail(upload, UploadFailureReason.FILE_MISSING);
                log.error("Temp file missing, upload marked FAILED");
                return;
            }

            IngestionResult result;
            try {
                result = ingest(upload, tempFileStore.resolve(storedFilename));
            } catch (UnsupportedStatementFormatException e) {
                fail(upload, UploadFailureReason.UNSUPPORTED_FORMAT);
                log.warn("Unsupported statement format: {}", e.getMessage());
                return;
            } catch (UnreadableStatementException e) {
                fail(upload, UploadFailureReason.UNREADABLE_FILE);
                log.warn("Unreadable statement file: {}", e.getMessage());
                return;
            }

            upload.markCompleted(result, clock.instant());
            uploadRepository.save(upload);
            log.info("Ingestion finished status={} bank={} total={} inserted={} duplicates={} failed={}",
                    upload.getStatus(), result.bankCode(), result.rowsTotal(), result.rowsInserted(),
                    result.rowsDuplicate(), result.rowsFailed());
        } catch (RuntimeException e) {
            log.error("Ingestion failed", e);
            markFailedSafely(uploadId);
        } finally {
            if (storedFilename != null) {
                tempFileStore.deleteQuietly(storedFilename);
            }
            MDC.remove(MDC_UPLOAD_ID);
        }
    }

    IngestionResult ingest(StatementUpload upload, Path file) {
        List<SheetRow> rows = fileReader.read(file, upload.getFileType());
        ParserRegistry.DetectedStatement detected = parserRegistry.detect(rows);
        ParseResult parsed = detected.parser().parse(rows, detected.headerIndex());

        List<HashedRow> hashed = parsed.rows().stream()
                .map(row -> hasher.hash(upload.getUserId(), parsed.accountLast4(), row))
                .toList();
        WriteResult written = batchWriter.write(
                upload.getUserId(), upload.getId(), parsed.bank(), parsed.accountLast4(), hashed);

        List<RowError> storedErrors = parsed.errors().size() > MAX_STORED_ROW_ERRORS
                ? parsed.errors().subList(0, MAX_STORED_ROW_ERRORS)
                : parsed.errors();
        return new IngestionResult(
                parsed.bank().name(),
                parsed.accountLast4(),
                parsed.totalRows(),
                written.inserted(),
                written.duplicates(),
                parsed.errors().size(),
                storedErrors);
    }

    private void fail(StatementUpload upload, UploadFailureReason reason) {
        upload.markFailed(reason, clock.instant());
        uploadRepository.save(upload);
    }

    /** Re-reads the row (the in-memory copy may be stale after the failure) and marks it FAILED. */
    private void markFailedSafely(long uploadId) {
        try {
            uploadRepository.findById(uploadId)
                    .filter(u -> !u.getStatus().isTerminal())
                    .ifPresent(u -> {
                        u.markFailed(UploadFailureReason.PROCESSING_ERROR, clock.instant());
                        uploadRepository.save(u);
                    });
        } catch (RuntimeException e) {
            log.error("Could not mark upload as FAILED", e);
        }
    }
}
