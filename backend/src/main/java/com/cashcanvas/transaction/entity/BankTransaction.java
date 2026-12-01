package com.cashcanvas.transaction.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One transaction from a statement. Named BankTransaction (table "transactions") so it is never
 * confused with @Transactional or Hibernate's own Transaction class.
 *
 * Rows are INSERTED by TransactionBatchWriter with plain JDBC (fast batch insert with duplicate skip);
 * this entity is used for reading and, from Day 3, for updating categories.
 * channel / category / categorySource are Strings for now and become enums on Day 3,
 * when the normaliser and the category list are built.
 */
@Entity
@Table(name = "transactions")
public class BankTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "upload_id", nullable = false, updatable = false)
    private Long uploadId;

    @Column(name = "bank_code", nullable = false, length = 16)
    private String bankCode;

    @Column(name = "account_last4", length = 4)
    private String accountLast4;

    @Column(name = "txn_date", nullable = false)
    private LocalDate txnDate;

    @Column(name = "value_date")
    private LocalDate valueDate;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 6)
    private Direction direction;

    @Column(name = "balance_after", precision = 15, scale = 2)
    private BigDecimal balanceAfter;

    @Column(name = "raw_narration", nullable = false, length = 512)
    private String rawNarration;

    @Column(name = "normalized_narration", nullable = false, length = 512)
    private String normalizedNarration;

    @Column(nullable = false, length = 16)
    private String channel;

    @Column(name = "merchant_key", length = 128)
    private String merchantKey;

    @Column(length = 128)
    private String vpa;

    @Column(nullable = false, length = 32)
    private String category;

    @Column(name = "category_source", nullable = false, length = 16)
    private String categorySource;

    @Column(name = "txn_hash", nullable = false, length = 64, updatable = false)
    private String txnHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BankTransaction() {
        // for JPA
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getUploadId() {
        return uploadId;
    }

    public String getBankCode() {
        return bankCode;
    }

    public String getAccountLast4() {
        return accountLast4;
    }

    public LocalDate getTxnDate() {
        return txnDate;
    }

    public LocalDate getValueDate() {
        return valueDate;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Direction getDirection() {
        return direction;
    }

    public BigDecimal getBalanceAfter() {
        return balanceAfter;
    }

    public String getRawNarration() {
        return rawNarration;
    }

    public String getNormalizedNarration() {
        return normalizedNarration;
    }

    public String getChannel() {
        return channel;
    }

    public String getMerchantKey() {
        return merchantKey;
    }

    public String getVpa() {
        return vpa;
    }

    public String getCategory() {
        return category;
    }

    public String getCategorySource() {
        return categorySource;
    }

    public String getTxnHash() {
        return txnHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
