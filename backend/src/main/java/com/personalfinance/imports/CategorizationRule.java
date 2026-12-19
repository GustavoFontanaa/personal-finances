package com.personalfinance.imports;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "categorization_rules")
public class CategorizationRule {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "match_type", nullable = false)
    private RuleMatchType matchType;

    @Column(nullable = false)
    private String pattern;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(nullable = false)
    private int priority = 100;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected CategorizationRule() {}

    public CategorizationRule(UUID id, String name, RuleMatchType matchType, String pattern,
                              UUID categoryId, int priority, Instant createdAt) {
        this.id = id;
        this.name = name.trim();
        this.matchType = matchType;
        this.pattern = pattern.trim();
        this.categoryId = categoryId;
        this.priority = priority;
        this.active = true;
        this.createdAt = createdAt;
    }

    public void update(String name, RuleMatchType matchType, String pattern, UUID categoryId,
                       Integer priority, Boolean active) {
        if (name != null && !name.isBlank()) this.name = name.trim();
        if (matchType != null) this.matchType = matchType;
        if (pattern != null && !pattern.isBlank()) this.pattern = pattern.trim();
        if (categoryId != null) this.categoryId = categoryId;
        if (priority != null) this.priority = priority;
        if (active != null) this.active = active;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public RuleMatchType getMatchType() { return matchType; }
    public String getPattern() { return pattern; }
    public UUID getCategoryId() { return categoryId; }
    public int getPriority() { return priority; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }
}
