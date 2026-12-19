package com.personalfinance.imports;

import com.personalfinance.ledger.TransactionType;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "parsed_transactions")
public class ParsedTransaction {

    @Id
    private UUID id;

    @Column(name = "batch_id", nullable = false)
    private UUID batchId;

    @Column(name = "import_file_id", nullable = false)
    private UUID importFileId;

    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "card_id")
    private UUID cardId;

    @Column(name = "transaction_date", nullable = false)
    private LocalDate transactionDate;

    @Column(name = "competence_date", nullable = false)
    private LocalDate competenceDate;

    @Column(name = "cash_date", nullable = false)
    private LocalDate cashDate;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount; // signed: negative = outflow/expense, positive = inflow/income

    @Column(nullable = false)
    private String description;

    @Column(name = "normalized_description", nullable = false)
    private String normalizedDescription;

    @Column(name = "fit_id", length = 128)
    private String fitId;

    @Column(name = "dedup_hash", nullable = false, length = 64)
    private String dedupHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "suggested_type", nullable = false)
    private TransactionType suggestedType;

    @Column(name = "suggested_category_id")
    private UUID suggestedCategoryId;

    @Column(name = "matched_rule_id")
    private UUID matchedRuleId;

    @Column(name = "installment_number")
    private Integer installmentNumber;

    @Column(name = "installment_total")
    private Integer installmentTotal;

    @Column(name = "is_duplicate", nullable = false)
    private boolean duplicate;

    @Column(name = "duplicate_reason", length = 120)
    private String duplicateReason;

    @Column(name = "matched_counterpart_staging_id")
    private UUID matchedCounterpartStagingId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StagingAction action = StagingAction.IMPORT;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ParsedTransaction() {}

    public static ParsedTransaction create(
            UUID batchId,
            UUID importFileId,
            UUID accountId,
            UUID cardId,
            LocalDate transactionDate,
            LocalDate competenceDate,
            LocalDate cashDate,
            BigDecimal amount,
            String description,
            String normalizedDescription,
            String fitId,
            String dedupHash,
            TransactionType suggestedType,
            UUID suggestedCategoryId,
            UUID matchedRuleId,
            Integer installmentNumber,
            Integer installmentTotal,
            boolean duplicate,
            String duplicateReason
    ) {
        ParsedTransaction p = new ParsedTransaction();
        p.id = UUID.randomUUID();
        p.batchId = batchId;
        p.importFileId = importFileId;
        p.accountId = accountId;
        p.cardId = cardId;
        p.transactionDate = transactionDate;
        p.competenceDate = competenceDate;
        p.cashDate = cashDate;
        p.amount = amount;
        p.description = description;
        p.normalizedDescription = normalizedDescription;
        p.fitId = fitId;
        p.dedupHash = dedupHash;
        p.suggestedType = suggestedType;
        p.suggestedCategoryId = suggestedCategoryId;
        p.matchedRuleId = matchedRuleId;
        p.installmentNumber = installmentNumber;
        p.installmentTotal = installmentTotal;
        p.duplicate = duplicate;
        p.duplicateReason = duplicateReason;
        p.action = duplicate ? StagingAction.SKIP : StagingAction.IMPORT;
        p.createdAt = Instant.now();
        return p;
    }

    public void updateReview(UUID categoryId, TransactionType type, StagingAction action,
                             LocalDate competenceDate, LocalDate cashDate) {
        if (categoryId != null) this.suggestedCategoryId = categoryId;
        if (type != null) this.suggestedType = type;
        if (action != null) this.action = action;
        if (competenceDate != null) this.competenceDate = competenceDate;
        if (cashDate != null) this.cashDate = cashDate;
    }

    public void setCategory(UUID categoryId) {
        this.suggestedCategoryId = categoryId;
    }

    public void setMatchedCounterpart(UUID counterpartId, TransactionType suggestedType) {
        this.matchedCounterpartStagingId = counterpartId;
        if (suggestedType != null) {
            this.suggestedType = suggestedType;
        }
    }

    public UUID getId() { return id; }
    public UUID getBatchId() { return batchId; }
    public UUID getImportFileId() { return importFileId; }
    public UUID getAccountId() { return accountId; }
    public UUID getCardId() { return cardId; }
    public LocalDate getTransactionDate() { return transactionDate; }
    public LocalDate getCompetenceDate() { return competenceDate; }
    public LocalDate getCashDate() { return cashDate; }
    public BigDecimal getAmount() { return amount; }
    public String getDescription() { return description; }
    public String getNormalizedDescription() { return normalizedDescription; }
    public String getFitId() { return fitId; }
    public String getDedupHash() { return dedupHash; }
    public TransactionType getSuggestedType() { return suggestedType; }
    public UUID getSuggestedCategoryId() { return suggestedCategoryId; }
    public UUID getMatchedRuleId() { return matchedRuleId; }
    public Integer getInstallmentNumber() { return installmentNumber; }
    public Integer getInstallmentTotal() { return installmentTotal; }
    public boolean isDuplicate() { return duplicate; }
    public String getDuplicateReason() { return duplicateReason; }
    public UUID getMatchedCounterpartStagingId() { return matchedCounterpartStagingId; }
    public StagingAction getAction() { return action; }
    public Instant getCreatedAt() { return createdAt; }
}
