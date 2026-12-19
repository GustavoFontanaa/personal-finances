package com.personalfinance.imports;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "import_batches")
public class ImportBatch {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BatchStatus status;

    @Column(name = "total_rows", nullable = false)
    private int totalRows;

    @Column(name = "new_rows", nullable = false)
    private int newRows;

    @Column(name = "duplicate_rows", nullable = false)
    private int duplicateRows;

    @Column(columnDefinition = "TEXT")
    private String summary;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "reverted_at")
    private Instant revertedAt;

    protected ImportBatch() {}

    public ImportBatch(UUID id, Instant createdAt) {
        this.id = id;
        this.status = BatchStatus.STAGING;
        this.createdAt = createdAt;
    }

    public void updateStats(int totalRows, int newRows, int duplicateRows, String summary) {
        this.totalRows = totalRows;
        this.newRows = newRows;
        this.duplicateRows = duplicateRows;
        this.summary = summary;
    }

    public void markConfirmed(Instant now) {
        this.status = BatchStatus.CONFIRMED;
        this.confirmedAt = now;
    }

    public void markReverted(Instant now) {
        this.status = BatchStatus.REVERTED;
        this.revertedAt = now;
    }

    public UUID getId() { return id; }
    public BatchStatus getStatus() { return status; }
    public int getTotalRows() { return totalRows; }
    public int getNewRows() { return newRows; }
    public int getDuplicateRows() { return duplicateRows; }
    public String getSummary() { return summary; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public Instant getRevertedAt() { return revertedAt; }
}
