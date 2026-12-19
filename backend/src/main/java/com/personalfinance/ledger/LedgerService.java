package com.personalfinance.ledger;

import com.personalfinance.cards.CardInvoice;
import com.personalfinance.cards.CardService;
import com.personalfinance.cards.CreditCard;
import com.personalfinance.cards.CreditCardRepository;
import com.personalfinance.common.ApiException;
import com.personalfinance.common.MoneyUtils;
import com.personalfinance.common.TextNormalizer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

@Service
public class LedgerService {

    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final LedgerTransactionRepository transactionRepository;
    private final InstallmentGroupRepository installmentGroupRepository;
    private final CreditCardRepository cardRepository;
    private final CardService cardService;

    public LedgerService(
            AccountRepository accountRepository,
            CategoryRepository categoryRepository,
            LedgerTransactionRepository transactionRepository,
            InstallmentGroupRepository installmentGroupRepository,
            CreditCardRepository cardRepository,
            CardService cardService
    ) {
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
        this.transactionRepository = transactionRepository;
        this.installmentGroupRepository = installmentGroupRepository;
        this.cardRepository = cardRepository;
        this.cardService = cardService;
    }

    public record AccountView(
            UUID id,
            String name,
            AccountType accountType,
            Institution institution,
            BigDecimal initialBalance,
            BigDecimal currentBalance,
            String color,
            boolean active
    ) {}

    public record TransactionView(
            UUID id,
            UUID sourceAccountId,
            String sourceAccountName,
            UUID destinationAccountId,
            String destinationAccountName,
            UUID categoryId,
            String categoryName,
            String categoryColor,
            String description,
            BigDecimal amount,
            LocalDate competenceDate,
            LocalDate cashDate,
            TransactionType transactionType,
            TransactionStatus status,
            UUID cardInvoiceId,
            UUID importBatchId,
            Integer installmentNumber,
            Integer installmentTotal,
            String notes,
            Instant createdAt
    ) {}

    @Transactional(readOnly = true)
    public List<AccountView> listAccounts() {
        return accountRepository.findBySystemFalseOrderByNameAsc().stream()
                .map(this::toAccountView)
                .toList();
    }

    @Transactional(readOnly = true)
    public BigDecimal computeBalance(Account account) {
        BigDecimal inflows = MoneyUtils.scale(transactionRepository.sumConfirmedInflows(account.getId()));
        BigDecimal outflows = MoneyUtils.scale(transactionRepository.sumConfirmedOutflows(account.getId()));
        return MoneyUtils.scale(account.getInitialBalance().add(inflows).subtract(outflows));
    }

    @Transactional(readOnly = true)
    public BigDecimal totalLiquidBalance() {
        List<Account> liquidAccounts = accountRepository.findByAccountTypeInAndSystemFalseAndActiveTrue(
                List.of(AccountType.CHECKING, AccountType.WALLET, AccountType.SAVINGS)
        );
        BigDecimal total = MoneyUtils.ZERO;
        for (Account acc : liquidAccounts) {
            total = total.add(computeBalance(acc));
        }
        return MoneyUtils.scale(total);
    }

    @Transactional
    public AccountView createAccount(String name, AccountType type, Institution institution,
                                     BigDecimal initialBalance, String color) {
        if (type == AccountType.INCOME || type == AccountType.EXPENSE) {
            throw ApiException.badRequest("Tipos de conta de sistema não podem ser criados manualmente.");
        }
        Account account = new Account(
                UUID.randomUUID(),
                name.trim(),
                type,
                institution == null ? Institution.OTHER : institution,
                MoneyUtils.scale(initialBalance),
                false,
                color,
                Instant.now()
        );
        return toAccountView(accountRepository.save(account));
    }

    @Transactional
    public AccountView updateAccount(UUID id, String name, Institution institution,
                                     BigDecimal initialBalance, String color, Boolean active) {
        Account account = accountRepository.findById(id)
                .filter(a -> !a.isSystem())
                .orElseThrow(() -> ApiException.notFound("Conta não encontrada."));
        account.update(name, institution,
                initialBalance == null ? null : MoneyUtils.scale(initialBalance), color, active);
        return toAccountView(accountRepository.save(account));
    }

    @Transactional
    public List<TransactionView> createManualTransaction(
            TransactionType type,
            UUID sourceAccountId,
            UUID destinationAccountId,
            UUID categoryId,
            String description,
            BigDecimal amount,
            LocalDate competenceDate,
            LocalDate cashDate,
            Integer installmentCount,
            String notes
    ) {
        BigDecimal positiveAmount = MoneyUtils.scale(amount);
        if (positiveAmount.compareTo(MoneyUtils.ZERO) <= 0) {
            throw ApiException.badRequest("O valor deve ser maior que zero.");
        }
        String cleanDesc = TextNormalizer.truncate(description, 255);
        String normDesc = TextNormalizer.normalizeDescription(cleanDesc);
        LocalDate effectiveComp = competenceDate == null ? LocalDate.now() : competenceDate;
        LocalDate effectiveCash = cashDate == null ? effectiveComp : cashDate;

        // Handle installment purchase (splits literally into monthly installments)
        if (installmentCount != null && installmentCount >= 2 && type == TransactionType.EXPENSE) {
            return createInstallmentExpense(
                    sourceAccountId, categoryId, cleanDesc, normDesc,
                    positiveAmount, effectiveComp, installmentCount, notes
            );
        }

        UUID resolvedSource = sourceAccountId;
        UUID resolvedDest = destinationAccountId;
        UUID invoiceId = null;

        switch (type) {
            case INCOME -> {
                if (destinationAccountId == null) {
                    throw ApiException.badRequest("Informe a conta de destino da receita.");
                }
                resolvedSource = Account.SYSTEM_INCOME_ID;
                resolvedDest = destinationAccountId;
            }
            case EXPENSE -> {
                if (sourceAccountId == null) {
                    throw ApiException.badRequest("Informe a conta ou cartão de origem da despesa.");
                }
                resolvedSource = sourceAccountId;
                resolvedDest = Account.SYSTEM_EXPENSE_ID;
                Optional<CreditCard> cardOpt = cardRepository.findByAccountId(sourceAccountId);
                if (cardOpt.isPresent()) {
                    CardInvoice inv = cardService.getOrCreateInvoiceForDate(cardOpt.get(), effectiveComp);
                    invoiceId = inv.getId();
                    effectiveCash = inv.getDueDate();
                }
            }
            case TRANSFER, CARD_PAYMENT, INVESTMENT_CONTRIBUTION, INVESTMENT_REDEMPTION -> {
                if (sourceAccountId == null || destinationAccountId == null) {
                    throw ApiException.badRequest("Informe conta de origem e conta de destino.");
                }
                if (sourceAccountId.equals(destinationAccountId)) {
                    throw ApiException.badRequest("Conta de origem e destino não podem ser iguais.");
                }
            }
            case REVERSAL -> throw ApiException.badRequest("Use o endpoint de estorno para reverter lançamentos.");
        }

        LedgerTransaction tx = LedgerTransaction.create(
                resolvedSource,
                resolvedDest,
                categoryId,
                cleanDesc,
                normDesc,
                positiveAmount,
                effectiveComp,
                effectiveCash,
                type,
                null,
                null,
                invoiceId,
                null,
                null,
                null,
                null,
                null,
                notes
        );
        transactionRepository.save(tx);
        if (invoiceId != null) {
            cardService.recalculateInvoice(invoiceId);
        }
        return List.of(toTransactionView(tx, loadAccountNames(), loadCategories()));
    }

    private List<TransactionView> createInstallmentExpense(
            UUID sourceAccountId,
            UUID categoryId,
            String description,
            String normDesc,
            BigDecimal totalAmount,
            LocalDate purchaseDate,
            int count,
            String notes
    ) {
        if (sourceAccountId == null) {
            throw ApiException.badRequest("Informe a conta ou cartão da compra parcelada.");
        }
        Optional<CreditCard> cardOpt = cardRepository.findByAccountId(sourceAccountId);
        List<BigDecimal> parts = MoneyUtils.splitInstallments(totalAmount, count);

        YearMonth firstMonth = cardOpt
                .map(card -> cardService.getOrCreateInvoiceForDate(card, purchaseDate))
                .map(inv -> YearMonth.parse(inv.getReferenceMonth()))
                .orElse(YearMonth.from(purchaseDate));

        InstallmentGroup group = new InstallmentGroup(
                UUID.randomUUID(),
                cardOpt.map(CreditCard::getId).orElse(null),
                sourceAccountId,
                categoryId,
                description,
                totalAmount,
                count,
                firstMonth.toString(),
                Instant.now()
        );
        installmentGroupRepository.save(group);

        List<LedgerTransaction> created = new ArrayList<>(count);
        Set<UUID> touchedInvoices = new HashSet<>();

        for (int i = 0; i < count; i++) {
            YearMonth month = firstMonth.plusMonths(i);
            UUID invoiceId = null;
            LocalDate compDate;
            LocalDate cashDate;

            if (cardOpt.isPresent()) {
                CardInvoice invoice = cardService.getOrCreateInvoiceForMonth(cardOpt.get(), month);
                invoiceId = invoice.getId();
                touchedInvoices.add(invoiceId);
                compDate = month.atDay(1);
                cashDate = invoice.getDueDate();
            } else {
                compDate = purchaseDate.plusMonths(i);
                cashDate = compDate;
            }

            String installmentDesc = description + " (" + (i + 1) + "/" + count + ")";
            LedgerTransaction tx = LedgerTransaction.create(
                    sourceAccountId,
                    Account.SYSTEM_EXPENSE_ID,
                    categoryId,
                    TextNormalizer.truncate(installmentDesc, 255),
                    TextNormalizer.normalizeDescription(installmentDesc),
                    parts.get(i),
                    compDate,
                    cashDate,
                    TransactionType.EXPENSE,
                    null,
                    null,
                    invoiceId,
                    group.getId(),
                    i + 1,
                    count,
                    null,
                    null,
                    notes
            );
            created.add(transactionRepository.save(tx));
        }

        touchedInvoices.forEach(cardService::recalculateInvoice);
        Map<UUID, String> accountNames = loadAccountNames();
        Map<UUID, Category> categories = loadCategories();
        return created.stream().map(tx -> toTransactionView(tx, accountNames, categories)).toList();
    }

    /**
     * Reverses a confirmed ledger entry immutably by creating an opposite REVERSAL entry
     * and marking the original as REVERSED.
     */
    @Transactional
    public TransactionView reverseTransaction(UUID transactionId, String reason) {
        LedgerTransaction original = transactionRepository.findById(transactionId)
                .orElseThrow(() -> ApiException.notFound("Lançamento não encontrado."));
        if (original.getStatus() == TransactionStatus.REVERSED) {
            throw ApiException.conflict("Este lançamento já foi estornado.");
        }
        if (original.getTransactionType() == TransactionType.REVERSAL) {
            throw ApiException.badRequest("Não é possível estornar um lançamento de estorno.");
        }

        original.markReversed();
        transactionRepository.save(original);

        LedgerTransaction reversal = LedgerTransaction.create(
                original.getDestinationAccountId(),
                original.getSourceAccountId(),
                original.getCategoryId(),
                TextNormalizer.truncate("Estorno: " + original.getDescription(), 255),
                TextNormalizer.normalizeDescription("ESTORNO " + original.getDescription()),
                original.getAmount(),
                original.getCompetenceDate(),
                original.getCashDate(),
                TransactionType.REVERSAL,
                original.getId(),
                original.getImportBatchId(),
                original.getCardInvoiceId(),
                original.getInstallmentGroupId(),
                original.getInstallmentNumber(),
                original.getInstallmentTotal(),
                null,
                null,
                reason
        );
        transactionRepository.save(reversal);

        if (original.getCardInvoiceId() != null) {
            cardService.recalculateInvoice(original.getCardInvoiceId());
        }
        return toTransactionView(reversal, loadAccountNames(), loadCategories());
    }

    @Transactional(readOnly = true)
    public List<TransactionView> listByMonth(String month, UUID accountId, UUID categoryId, TransactionType type) {
        YearMonth ym = (month == null || month.isBlank()) ? YearMonth.now() : YearMonth.parse(month);
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();

        Map<UUID, String> accountNames = loadAccountNames();
        Map<UUID, Category> categories = loadCategories();

        return transactionRepository.findByCompetenceDateBetweenOrderByCompetenceDateDescCreatedAtDesc(start, end)
                .stream()
                .filter(tx -> tx.getTransactionType() != TransactionType.REVERSAL)
                .filter(tx -> accountId == null
                        || tx.getSourceAccountId().equals(accountId)
                        || tx.getDestinationAccountId().equals(accountId))
                .filter(tx -> categoryId == null || categoryId.equals(tx.getCategoryId()))
                .filter(tx -> type == null || tx.getTransactionType() == type)
                .map(tx -> toTransactionView(tx, accountNames, categories))
                .toList();
    }

    public AccountView toAccountView(Account a) {
        return new AccountView(
                a.getId(),
                a.getName(),
                a.getAccountType(),
                a.getInstitution(),
                a.getInitialBalance(),
                computeBalance(a),
                a.getColor(),
                a.isActive()
        );
    }

    public Map<UUID, String> loadAccountNames() {
        Map<UUID, String> map = new HashMap<>();
        accountRepository.findAll().forEach(a -> map.put(a.getId(), a.getName()));
        return map;
    }

    public Map<UUID, Category> loadCategories() {
        Map<UUID, Category> map = new HashMap<>();
        categoryRepository.findAll().forEach(c -> map.put(c.getId(), c));
        return map;
    }

    public TransactionView toTransactionView(LedgerTransaction tx, Map<UUID, String> accountNames,
                                             Map<UUID, Category> categories) {
        Category cat = tx.getCategoryId() == null ? null : categories.get(tx.getCategoryId());
        return new TransactionView(
                tx.getId(),
                tx.getSourceAccountId(),
                accountNames.getOrDefault(tx.getSourceAccountId(), "—"),
                tx.getDestinationAccountId(),
                accountNames.getOrDefault(tx.getDestinationAccountId(), "—"),
                tx.getCategoryId(),
                cat == null ? null : cat.getName(),
                cat == null ? null : cat.getColor(),
                tx.getDescription(),
                tx.getAmount(),
                tx.getCompetenceDate(),
                tx.getCashDate(),
                tx.getTransactionType(),
                tx.getStatus(),
                tx.getCardInvoiceId(),
                tx.getImportBatchId(),
                tx.getInstallmentNumber(),
                tx.getInstallmentTotal(),
                tx.getNotes(),
                tx.getCreatedAt()
        );
    }
}
