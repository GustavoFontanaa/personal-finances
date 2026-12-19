package com.personalfinance.imports;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "import_files")
public class ImportFile {

    @Id
    private UUID id;

    @Column(name = "batch_id", nullable = false)
    private UUID batchId;

    @Column(name = "original_filename", nullable = false)
    private String originalFilename;

    @Enumerated(EnumType.STRING)
    @Column(name = "file_format", nullable = false)
    private ImportFormat fileFormat;

    @Column(name = "sha256_hash", nullable = false, length = 64)
    private String sha256Hash;

    @Column(name = "bank_hint")
    private String bankHint;

    @Column(name = "target_account_id")
    private UUID targetAccountId;

    @Column(name = "target_card_id")
    private UUID targetCardId;

    @Column(name = "statement_total", precision = 19, scale = 2)
    private BigDecimal statementTotal;

    @Column(name = "reference_month", length = 7)
    private String referenceMonth;

    @Column(name = "encrypted_pdf", nullable = false)
    private boolean encryptedPdf;

    @Column(name = "already_imported", nullable = false)
    private boolean alreadyImported;

    @Column(columnDefinition = "TEXT")
    private String warnings;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ImportFile() {}

    public ImportFile(
            UUID id,
            UUID batchId,
            String originalFilename,
            ImportFormat fileFormat,
            String sha256Hash,
            String bankHint,
            UUID targetAccountId,
            UUID targetCardId,
            BigDecimal statementTotal,
            String referenceMonth,
            boolean encryptedPdf,
            boolean alreadyImported,
            String warnings,
            Instant createdAt
    ) {
        this.id = id;
        this.batchId = batchId;
        this.originalFilename = originalFilename;
        this.fileFormat = fileFormat;
        this.sha256Hash = sha256Hash;
        this.bankHint = bankHint;
        this.targetAccountId = targetAccountId;
        this.targetCardId = targetCardId;
        this.statementTotal = statementTotal;
        this.referenceMonth = referenceMonth;
        this.encryptedPdf = encryptedPdf;
        this.alreadyImported = alreadyImported;
        this.warnings = warnings;
        this.createdAt = createdAt;
    }

    public void updateStatementTotal(BigDecimal statementTotal) {
        this.statementTotal = statementTotal;
    }

    public UUID getId() { return id; }
    public UUID getBatchId() { return batchId; }
    public String getOriginalFilename() { return originalFilename; }
    public ImportFormat getFileFormat() { return fileFormat; }
    public String getSha256Hash() { return sha256Hash; }
    public String getBankHint() { return bankHint; }
    public UUID getTargetAccountId() { return targetAccountId; }
    public UUID getTargetCardId() { return targetCardId; }
    public BigDecimal getStatementTotal() { return statementTotal; }
    public String getReferenceMonth() { return referenceMonth; }
    public boolean isEncryptedPdf() { return encryptedPdf; }
    public boolean isAlreadyImported() { return alreadyImported; }
    public String getWarnings() { return warnings; }
    public Instant getCreatedAt() { return createdAt; }
}
