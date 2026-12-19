package com.personalfinance.ledger;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "accounts")
public class Account {

    public static final UUID SYSTEM_INCOME_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    public static final UUID SYSTEM_EXPENSE_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Id
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false)
    private AccountType accountType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Institution institution;

    @Column(name = "initial_balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal initialBalance;

    @Column(name = "is_system", nullable = false)
    private boolean system;

    @Column(nullable = false)
    private boolean active = true;

    @Column(nullable = false)
    private String color;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Account() {}

    public Account(
            UUID id,
            String name,
            AccountType accountType,
            Institution institution,
            BigDecimal initialBalance,
            boolean system,
            String color,
            Instant createdAt
    ) {
        this.id = id;
        this.name = name;
        this.accountType = accountType;
        this.institution = institution;
        this.initialBalance = initialBalance;
        this.system = system;
        this.active = true;
        this.color = color == null || color.isBlank() ? "#3B82F6" : color;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public AccountType getAccountType() { return accountType; }
    public Institution getInstitution() { return institution; }
    public BigDecimal getInitialBalance() { return initialBalance; }
    public boolean isSystem() { return system; }
    public boolean isActive() { return active; }
    public String getColor() { return color; }
    public Instant getCreatedAt() { return createdAt; }

    public void update(String name, Institution institution, BigDecimal initialBalance, String color, Boolean active) {
        if (name != null && !name.isBlank()) this.name = name.trim();
        if (institution != null) this.institution = institution;
        if (initialBalance != null) this.initialBalance = initialBalance;
        if (color != null && !color.isBlank()) this.color = color;
        if (active != null) this.active = active;
    }
}
