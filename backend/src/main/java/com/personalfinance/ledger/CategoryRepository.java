package com.personalfinance.ledger;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {
    List<Category> findByActiveTrueOrderByKindAscNameAsc();
    List<Category> findAllByOrderByKindAscNameAsc();
}
