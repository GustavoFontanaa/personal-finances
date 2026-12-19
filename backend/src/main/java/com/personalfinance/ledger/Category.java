package com.personalfinance.ledger;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "categories")
public class Category {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CategoryKind kind;

    @Column(nullable = false)
    private String color;

    @Column(nullable = false)
    private String icon;

    @Column(name = "monthly_budget", precision = 19, scale = 2)
    private BigDecimal monthlyBudget;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Category() {}

    public Category(
            UUID id,
            String name,
            CategoryKind kind,
            String color,
            String icon,
            BigDecimal monthlyBudget,
            Instant createdAt
    ) {
        this.id = id;
        this.name = name.trim();
        this.kind = kind;
        this.color = color == null || color.isBlank() ? "#64748B" : color;
        this.icon = icon == null || icon.isBlank() ? "tag" : icon;
        this.monthlyBudget = monthlyBudget;
        this.active = true;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public CategoryKind getKind() { return kind; }
    public String getColor() { return color; }
    public String getIcon() { return icon; }
    public BigDecimal getMonthlyBudget() { return monthlyBudget; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }

    public void update(String name, String color, String icon, BigDecimal monthlyBudget, Boolean active) {
        if (name != null && !name.isBlank()) this.name = name.trim();
        if (color != null && !color.isBlank()) this.color = color;
        if (icon != null && !icon.isBlank()) this.icon = icon;
        this.monthlyBudget = monthlyBudget;
        if (active != null) this.active = active;
    }
}
