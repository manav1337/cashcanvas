package com.cashcanvas.transaction.repository;

/** inserted + duplicates = number of valid rows handed to the writer. */
public record WriteResult(int inserted, int duplicates) {
}
