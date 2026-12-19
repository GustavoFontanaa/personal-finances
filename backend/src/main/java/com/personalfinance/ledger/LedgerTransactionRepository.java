package com.personalfinance.ledger;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, UUID> {

    List<LedgerTransaction> findByCompetenceDateBetweenOrderByCompetenceDateDescCreatedAtDesc(
            LocalDate start, LocalDate end
    );

    List<LedgerTransaction> findByImportBatchIdAndStatus(UUID importBatchId, TransactionStatus status);

    List<LedgerTransaction> findByCardInvoiceIdAndStatus(UUID cardInvoiceId, TransactionStatus status);

    boolean existsByExternalFitIdAndStatus(String externalFitId, TransactionStatus status);

    boolean existsByDedupHashAndStatus(String dedupHash, TransactionStatus status);

    @Query("""
        SELECT COALESCE(SUM(t.amount), 0)
        FROM LedgerTransaction t
        WHERE t.destinationAccountId = :accountId
          AND t.status = 'CONFIRMED'
          AND t.transactionType <> 'REVERSAL'
    """)
    BigDecimal sumConfirmedInflows(@Param("accountId") UUID accountId);

    @Query("""
        SELECT COALESCE(SUM(t.amount), 0)
        FROM LedgerTransaction t
        WHERE t.sourceAccountId = :accountId
          AND t.status = 'CONFIRMED'
          AND t.transactionType <> 'REVERSAL'
    """)
    BigDecimal sumConfirmedOutflows(@Param("accountId") UUID accountId);

    @Query("""
        SELECT t FROM LedgerTransaction t
        WHERE t.status = 'CONFIRMED'
          AND t.transactionType IN :types
          AND t.competenceDate BETWEEN :start AND :end
        ORDER BY t.competenceDate DESC, t.createdAt DESC
    """)
    List<LedgerTransaction> findConfirmedByTypesAndCompetenceBetween(
            @Param("types") List<TransactionType> types,
            @Param("start") LocalDate start,
            @Param("end") LocalDate end
    );

    @Query("""
        SELECT t FROM LedgerTransaction t
        WHERE t.status = 'CONFIRMED'
          AND t.transactionType <> 'REVERSAL'
          AND t.competenceDate BETWEEN :start AND :end
        ORDER BY t.competenceDate DESC, t.createdAt DESC
    """)
    List<LedgerTransaction> findActiveByCompetenceBetween(
            @Param("start") LocalDate start,
            @Param("end") LocalDate end
    );

    @Query("""
        SELECT t FROM LedgerTransaction t
        WHERE t.status = 'CONFIRMED'
          AND t.transactionType <> 'REVERSAL'
        ORDER BY t.competenceDate DESC, t.createdAt DESC
    """)
    List<LedgerTransaction> findAllActive();
}
