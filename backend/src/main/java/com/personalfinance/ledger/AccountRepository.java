package com.personalfinance.ledger;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {
    List<Account> findBySystemFalseOrderByNameAsc();
    List<Account> findBySystemFalseAndActiveTrueOrderByNameAsc();
    List<Account> findByAccountTypeInAndSystemFalseAndActiveTrue(List<AccountType> types);
}
