package com.personalfinance.ledger;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface InstallmentGroupRepository extends JpaRepository<InstallmentGroup, UUID> {}
