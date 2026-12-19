package com.personalfinance.cards;

import com.personalfinance.ledger.Institution;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "credit_cards")
public class CreditCard {

    @Id
    private UUID id;

    @Column(name = "account_id", nullable = false, unique = true)
    private UUID accountId;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Institution issuer;

    @Column(name = "last_four", length = 4)
    private String lastFour;

    @Column(name = "closing_day", nullable = false)
    private int closingDay;

    @Column(name = "due_day", nullable = false)
    private int dueDay;

    @Column(name = "credit_limit", nullable = false, precision = 19, scale = 2)
    private BigDecimal creditLimit;

    @Column(nullable = false)
    private String color;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected CreditCard() {}

    public CreditCard(
            UUID id,
            UUID accountId,
            String name,
            Institution issuer,
            String lastFour,
            int closingDay,
            int dueDay,
            BigDecimal creditLimit,
            String color,
            Instant createdAt
    ) {
        this.id = id;
        this.accountId = accountId;
        this.name = name.trim();
        this.issuer = issuer;
        this.lastFour = lastFour == null || lastFour.isBlank() ? null : lastFour.trim();
        this.closingDay = closingDay;
        this.dueDay = dueDay;
        this.creditLimit = creditLimit;
        this.color = color == null || color.isBlank() ? "#8B5CF6" : color;
        this.active = true;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getAccountId() { return accountId; }
    public String getName() { return name; }
    public Institution getIssuer() { return issuer; }
    public String getLastFour() { return lastFour; }
    public int getClosingDay() { return closingDay; }
    public int getDueDay() { return dueDay; }
    public BigDecimal getCreditLimit() { return creditLimit; }
    public String getColor() { return color; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }

    public void update(String name, Institution issuer, String lastFour, Integer closingDay, Integer dueDay,
                       BigDecimal creditLimit, String color, Boolean active) {
        if (name != null && !name.isBlank()) this.name = name.trim();
        if (issuer != null) this.issuer = issuer;
        this.lastFour = (lastFour == null || lastFour.isBlank()) ? null : lastFour.trim();
        if (closingDay != null) this.closingDay = closingDay;
        if (dueDay != null) this.dueDay = dueDay;
        if (creditLimit != null) this.creditLimit = creditLimit;
        if (color != null && !color.isBlank()) this.color = color;
        if (active != null) this.active = active;
    }
}
