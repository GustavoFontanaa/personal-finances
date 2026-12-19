package com.personalfinance.cards;

import com.personalfinance.common.MoneyUtils;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "card_invoices")
public class CardInvoice {

    @Id
    private UUID id;

    @Column(name = "card_id", nullable = false)
    private UUID cardId;

    @Column(name = "reference_month", nullable = false, length = 7)
    private String referenceMonth;

    @Column(name = "closing_date", nullable = false)
    private LocalDate closingDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "calculated_total", nullable = false, precision = 19, scale = 2)
    private BigDecimal calculatedTotal;

    @Column(name = "consolidated_total", precision = 19, scale = 2)
    private BigDecimal consolidatedTotal;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InvoiceStatus status = InvoiceStatus.OPEN;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CardInvoice() {}

    public CardInvoice(UUID id, UUID cardId, String referenceMonth, LocalDate closingDate, LocalDate dueDate) {
        this.id = id;
        this.cardId = cardId;
        this.referenceMonth = referenceMonth;
        this.closingDate = closingDate;
        this.dueDate = dueDate;
        this.calculatedTotal = MoneyUtils.ZERO;
        this.status = InvoiceStatus.OPEN;
        this.updatedAt = Instant.now();
    }

    public void updateCalculatedTotal(BigDecimal total) {
        this.calculatedTotal = MoneyUtils.scale(total);
        this.updatedAt = Instant.now();
    }

    public void setConsolidatedTotal(BigDecimal consolidatedTotal, String notes) {
        this.consolidatedTotal = consolidatedTotal == null ? null : MoneyUtils.scale(consolidatedTotal);
        if (notes != null) {
            this.notes = notes;
        }
        this.updatedAt = Instant.now();
    }

    public void setStatus(InvoiceStatus status) {
        this.status = status;
        this.updatedAt = Instant.now();
    }

    public BigDecimal getDivergence() {
        if (consolidatedTotal == null) {
            return MoneyUtils.ZERO;
        }
        return MoneyUtils.scale(consolidatedTotal.subtract(calculatedTotal));
    }

    public boolean hasDivergence() {
        return consolidatedTotal != null && getDivergence().compareTo(MoneyUtils.ZERO) != 0;
    }

    public UUID getId() { return id; }
    public UUID getCardId() { return cardId; }
    public String getReferenceMonth() { return referenceMonth; }
    public LocalDate getClosingDate() { return closingDate; }
    public LocalDate getDueDate() { return dueDate; }
    public BigDecimal getCalculatedTotal() { return calculatedTotal; }
    public BigDecimal getConsolidatedTotal() { return consolidatedTotal; }
    public InvoiceStatus getStatus() { return status; }
    public String getNotes() { return notes; }
    public Instant getUpdatedAt() { return updatedAt; }
}
