package com.personalfinance.imports;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ImportFileRepository extends JpaRepository<ImportFile, UUID> {
    List<ImportFile> findByBatchIdOrderByCreatedAtAsc(UUID batchId);
    boolean existsBySha256HashAndBatchIdIn(String sha256Hash, List<UUID> batchIds);
}
