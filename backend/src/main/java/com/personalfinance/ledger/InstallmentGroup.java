package com.personalfinance.ledger;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "installment_groups")
public class InstallmentGroup {

    @Id
    private UUID id;

    @Column(name = "card_id")
    private UUID cardId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(nullable = false)
    private String description;

    @Column(name = "total_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "installment_count", nullable = false)
    private int installmentCount;

    @Column(name = "first_competence_month", nullable = false, length = 7)
    private String firstCompetenceMonth;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected InstallmentGroup() {}

    public InstallmentGroup(
            UUID id,
            UUID cardId,
            UUID accountId,
            UUID categoryId,
            String description,
            BigDecimal totalAmount,
            int installmentCount,
            String firstCompetenceMonth,
            Instant createdAt
    ) {
        this.id = id;
        this.cardId = cardId;
        this.accountId = accountId;
        this.categoryId = categoryId;
        this.description = description;
        this.totalAmount = totalAmount;
        this.installmentCount = installmentCount;
        this.firstCompetenceMonth = firstCompetenceMonth;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getCardId() { return cardId; }
    public UUID getAccountId() { return accountId; }
    public UUID getCategoryId() { return categoryId; }
    public String getDescription() { return description; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public int getInstallmentCount() { return installmentCount; }
    public String getFirstCompetenceMonth() { return firstCompetenceMonth; }
    public Instant getCreatedAt() { return createdAt; }
}
