package com.personalfinance.cards;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CardInvoiceRepository extends JpaRepository<CardInvoice, UUID> {
    Optional<CardInvoice> findByCardIdAndReferenceMonth(UUID cardId, String referenceMonth);
    List<CardInvoice> findByCardIdOrderByReferenceMonthDesc(UUID cardId);
    List<CardInvoice> findByReferenceMonth(String referenceMonth);
}
