package com.cashcanvas.transaction.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.cashcanvas.transaction.entity.BankTransaction;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, Long> {

    long countByUserId(Long userId);

    long countByUploadId(Long uploadId);

    List<BankTransaction> findByUploadIdOrderByTxnDateAscIdAsc(Long uploadId);
}
