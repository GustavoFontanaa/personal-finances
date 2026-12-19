package com.personalfinance.cards;

import com.personalfinance.common.ApiException;
import com.personalfinance.common.MoneyUtils;
import com.personalfinance.ledger.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@Service
public class CardService {

    private final CreditCardRepository cardRepository;
    private final CardInvoiceRepository invoiceRepository;
    private final AccountRepository accountRepository;
    private final LedgerTransactionRepository transactionRepository;

    public CardService(
            CreditCardRepository cardRepository,
            CardInvoiceRepository invoiceRepository,
            AccountRepository accountRepository,
            LedgerTransactionRepository transactionRepository
    ) {
        this.cardRepository = cardRepository;
        this.invoiceRepository = invoiceRepository;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
    }

    public record CardView(
            UUID id,
            UUID accountId,
            String name,
            Institution issuer,
            String lastFour,
            int closingDay,
            int dueDay,
            BigDecimal creditLimit,
            String color,
            boolean active,
            BigDecimal currentInvoiceTotal,
            String currentReferenceMonth
    ) {}

    public record InvoiceView(
            UUID id,
            UUID cardId,
            String cardName,
            String referenceMonth,
            LocalDate closingDate,
            LocalDate dueDate,
            BigDecimal calculatedTotal,
            BigDecimal consolidatedTotal,
            BigDecimal divergence,
            boolean hasDivergence,
            InvoiceStatus status,
            String notes
    ) {}

    @Transactional(readOnly = true)
    public List<CardView> listCards() {
        String currentMonth = YearMonth.now().toString();
        return cardRepository.findAllByOrderByNameAsc().stream().map(card -> {
            BigDecimal currentTotal = invoiceRepository
                    .findByCardIdAndReferenceMonth(card.getId(), currentMonth)
                    .map(CardInvoice::getCalculatedTotal)
                    .orElse(MoneyUtils.ZERO);
            return new CardView(
                    card.getId(), card.getAccountId(), card.getName(), card.getIssuer(),
                    card.getLastFour(), card.getClosingDay(), card.getDueDay(),
                    card.getCreditLimit(), card.getColor(), card.isActive(),
                    currentTotal, currentMonth
            );
        }).toList();
    }

    @Transactional
    public CreditCard createCard(
            String name,
            Institution issuer,
            String lastFour,
            int closingDay,
            int dueDay,
            BigDecimal creditLimit,
            String color
    ) {
        if (closingDay < 1 || closingDay > 31 || dueDay < 1 || dueDay > 31) {
            throw ApiException.badRequest("Dia de fechamento e vencimento devem estar entre 1 e 31.");
        }
        Instant now = Instant.now();
        Account cardAccount = new Account(
                UUID.randomUUID(),
                name.trim(),
                AccountType.CREDIT_CARD,
                issuer == null ? Institution.OTHER : issuer,
                MoneyUtils.ZERO,
                false,
                color,
                now
        );
        accountRepository.save(cardAccount);

        CreditCard card = new CreditCard(
                UUID.randomUUID(),
                cardAccount.getId(),
                name.trim(),
                issuer == null ? Institution.OTHER : issuer,
                lastFour,
                closingDay,
                dueDay,
                MoneyUtils.scale(creditLimit),
                color,
                now
        );
        return cardRepository.save(card);
    }

    @Transactional
    public CreditCard updateCard(
            UUID cardId,
            String name,
            Institution issuer,
            String lastFour,
            Integer closingDay,
            Integer dueDay,
            BigDecimal creditLimit,
            String color,
            Boolean active
    ) {
        CreditCard card = cardRepository.findById(cardId)
                .orElseThrow(() -> ApiException.notFound("Cartão não encontrado."));
        card.update(name, issuer, lastFour, closingDay, dueDay,
                creditLimit == null ? null : MoneyUtils.scale(creditLimit), color, active);
        accountRepository.findById(card.getAccountId())
                .ifPresent(acc -> acc.update(card.getName(), card.getIssuer(), null, card.getColor(), card.isActive()));
        return cardRepository.save(card);
    }

    @Transactional
    public CardInvoice getOrCreateInvoiceForDate(CreditCard card, LocalDate purchaseDate) {
        CardCycleCalculator.CycleDates cycle = CardCycleCalculator.forPurchaseDate(
                purchaseDate, card.getClosingDay(), card.getDueDay()
        );
        return getOrCreateInvoiceForMonth(card, cycle.referenceMonth());
    }

    @Transactional
    public CardInvoice getOrCreateInvoiceForMonth(CreditCard card, YearMonth referenceMonth) {
        String key = referenceMonth.toString();
        return invoiceRepository.findByCardIdAndReferenceMonth(card.getId(), key)
                .orElseGet(() -> {
                    CardCycleCalculator.CycleDates cycle = CardCycleCalculator.forReferenceMonth(
                            referenceMonth, card.getClosingDay(), card.getDueDay()
                    );
                    CardInvoice invoice = new CardInvoice(
                            UUID.randomUUID(),
                            card.getId(),
                            key,
                            cycle.closingDate(),
                            cycle.dueDate()
                    );
                    return invoiceRepository.save(invoice);
                });
    }

    @Transactional
    public CardInvoice recalculateInvoice(UUID invoiceId) {
        CardInvoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> ApiException.notFound("Fatura não encontrada."));
        CreditCard card = cardRepository.findById(invoice.getCardId())
                .orElseThrow(() -> ApiException.notFound("Cartão não encontrado."));

        List<LedgerTransaction> txs = transactionRepository.findByCardInvoiceIdAndStatus(
                invoiceId, TransactionStatus.CONFIRMED
        );
        BigDecimal total = MoneyUtils.ZERO;
        for (LedgerTransaction tx : txs) {
            if (tx.getTransactionType() == TransactionType.EXPENSE
                    && tx.getSourceAccountId().equals(card.getAccountId())) {
                total = total.add(tx.getAmount());
            } else if (tx.getTransactionType() == TransactionType.INCOME
                    && tx.getDestinationAccountId().equals(card.getAccountId())) {
                // Refunds/estornos on the card reduce the invoice total
                total = total.subtract(tx.getAmount());
            }
        }
        invoice.updateCalculatedTotal(total);
        return invoiceRepository.save(invoice);
    }

    @Transactional(readOnly = true)
    public List<InvoiceView> listInvoices(UUID cardId) {
        CreditCard card = cardRepository.findById(cardId)
                .orElseThrow(() -> ApiException.notFound("Cartão não encontrado."));
        return invoiceRepository.findByCardIdOrderByReferenceMonthDesc(cardId).stream()
                .map(inv -> toInvoiceView(inv, card.getName()))
                .toList();
    }

    @Transactional
    public InvoiceView updateConsolidatedTotal(UUID invoiceId, BigDecimal consolidatedTotal, InvoiceStatus status, String notes) {
        CardInvoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> ApiException.notFound("Fatura não encontrada."));
        CreditCard card = cardRepository.findById(invoice.getCardId())
                .orElseThrow(() -> ApiException.notFound("Cartão não encontrado."));
        invoice.setConsolidatedTotal(consolidatedTotal, notes);
        if (status != null) {
            invoice.setStatus(status);
        }
        invoiceRepository.save(invoice);
        return toInvoiceView(invoice, card.getName());
    }

    public InvoiceView toInvoiceView(CardInvoice inv, String cardName) {
        return new InvoiceView(
                inv.getId(),
                inv.getCardId(),
                cardName,
                inv.getReferenceMonth(),
                inv.getClosingDate(),
                inv.getDueDate(),
                inv.getCalculatedTotal(),
                inv.getConsolidatedTotal(),
                inv.getDivergence(),
                inv.hasDivergence(),
                inv.getStatus(),
                inv.getNotes()
        );
    }
}
