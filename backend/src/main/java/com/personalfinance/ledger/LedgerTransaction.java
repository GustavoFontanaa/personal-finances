package com.personalfinance.ledger;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Immutable ledger entry using simplified double-entry accounting:
 * every entry moves a positive amount from sourceAccountId to destinationAccountId.
 * Corrections must create a REVERSAL entry rather than editing/deleting confirmed entries.
 */
@Entity
@Table(name = "ledger_transactions")
public class LedgerTransaction {

    @Id
    private UUID id;

    @Column(name = "source_account_id", nullable = false)
    private UUID sourceAccountId;

    @Column(name = "destination_account_id", nullable = false)
    private UUID destinationAccountId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(nullable = false)
    private String description;

    @Column(name = "normalized_description", nullable = false)
    private String normalizedDescription;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "competence_date", nullable = false)
    private LocalDate competenceDate;

    @Column(name = "cash_date", nullable = false)
    private LocalDate cashDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false)
    private TransactionType transactionType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionStatus status = TransactionStatus.CONFIRMED;

    @Column(name = "reverses_transaction_id")
    private UUID reversesTransactionId;

    @Column(name = "import_batch_id")
    private UUID importBatchId;

    @Column(name = "card_invoice_id")
    private UUID cardInvoiceId;

    @Column(name = "installment_group_id")
    private UUID installmentGroupId;

    @Column(name = "installment_number")
    private Integer installmentNumber;

    @Column(name = "installment_total")
    private Integer installmentTotal;

    @Column(name = "external_fit_id", length = 128)
    private String externalFitId;

    @Column(name = "dedup_hash", length = 64)
    private String dedupHash;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LedgerTransaction() {}

    public static LedgerTransaction create(
            UUID sourceAccountId,
            UUID destinationAccountId,
            UUID categoryId,
            String description,
            String normalizedDescription,
            BigDecimal amount,
            LocalDate competenceDate,
            LocalDate cashDate,
            TransactionType type,
            UUID reversesTransactionId,
            UUID importBatchId,
            UUID cardInvoiceId,
            UUID installmentGroupId,
            Integer installmentNumber,
            Integer installmentTotal,
            String externalFitId,
            String dedupHash,
            String notes
    ) {
        LedgerTransaction tx = new LedgerTransaction();
        tx.id = UUID.randomUUID();
        tx.sourceAccountId = sourceAccountId;
        tx.destinationAccountId = destinationAccountId;
        tx.categoryId = categoryId;
        tx.description = description;
        tx.normalizedDescription = normalizedDescription;
        tx.amount = amount;
        tx.competenceDate = competenceDate;
        tx.cashDate = cashDate;
        tx.transactionType = type;
        tx.status = TransactionStatus.CONFIRMED;
        tx.reversesTransactionId = reversesTransactionId;
        tx.importBatchId = importBatchId;
        tx.cardInvoiceId = cardInvoiceId;
        tx.installmentGroupId = installmentGroupId;
        tx.installmentNumber = installmentNumber;
        tx.installmentTotal = installmentTotal;
        tx.externalFitId = externalFitId;
        tx.dedupHash = dedupHash;
        tx.notes = notes;
        tx.createdAt = Instant.now();
        return tx;
    }

    public void markReversed() {
        this.status = TransactionStatus.REVERSED;
    }

    public UUID getId() { return id; }
    public UUID getSourceAccountId() { return sourceAccountId; }
    public UUID getDestinationAccountId() { return destinationAccountId; }
    public UUID getCategoryId() { return categoryId; }
    public String getDescription() { return description; }
    public String getNormalizedDescription() { return normalizedDescription; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getCompetenceDate() { return competenceDate; }
    public LocalDate getCashDate() { return cashDate; }
    public TransactionType getTransactionType() { return transactionType; }
    public TransactionStatus getStatus() { return status; }
    public UUID getReversesTransactionId() { return reversesTransactionId; }
    public UUID getImportBatchId() { return importBatchId; }
    public UUID getCardInvoiceId() { return cardInvoiceId; }
    public UUID getInstallmentGroupId() { return installmentGroupId; }
    public Integer getInstallmentNumber() { return installmentNumber; }
    public Integer getInstallmentTotal() { return installmentTotal; }
    public String getExternalFitId() { return externalFitId; }
    public String getDedupHash() { return dedupHash; }
    public String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }
}
