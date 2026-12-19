package com.personalfinance.imports;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ParsedTransactionRepository extends JpaRepository<ParsedTransaction, UUID> {
    List<ParsedTransaction> findByBatchIdOrderByTransactionDateAscCreatedAtAsc(UUID batchId);
}
