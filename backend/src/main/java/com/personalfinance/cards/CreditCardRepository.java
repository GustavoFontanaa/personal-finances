package com.personalfinance.cards;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CreditCardRepository extends JpaRepository<CreditCard, UUID> {
    List<CreditCard> findByActiveTrueOrderByNameAsc();
    List<CreditCard> findAllByOrderByNameAsc();
    Optional<CreditCard> findByAccountId(UUID accountId);
}
