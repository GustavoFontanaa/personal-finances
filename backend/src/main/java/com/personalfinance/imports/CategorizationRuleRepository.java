package com.personalfinance.imports;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CategorizationRuleRepository extends JpaRepository<CategorizationRule, UUID> {
    List<CategorizationRule> findByActiveTrueOrderByPriorityAscNameAsc();
    List<CategorizationRule> findAllByOrderByPriorityAscNameAsc();
}
