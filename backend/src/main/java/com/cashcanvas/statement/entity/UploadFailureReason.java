package com.cashcanvas.statement.entity;

/** File-level failure reasons. Row-level problems go into error_summary instead. */
public enum UploadFailureReason {
    /** The async pool and its queue were full when the upload arrived (API returned 429). */
    QUEUE_FULL,
    /** The app restarted while this job was queued or running. */
    INTERRUPTED_BY_RESTART,
    /** The temp file disappeared before the worker picked the job up. */
    FILE_MISSING,
    /** The file opened fine, but no parser recognised its header row (unsupported bank or layout). */
    UNSUPPORTED_FORMAT,
    /** The file could not be read as a spreadsheet/CSV (corrupt, password-protected, too many rows). */
    UNREADABLE_FILE,
    /** Any unexpected exception in the worker. Details are in the logs, not the API. */
    PROCESSING_ERROR
}
