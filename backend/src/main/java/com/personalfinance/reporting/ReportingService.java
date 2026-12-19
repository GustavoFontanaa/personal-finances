package com.personalfinance.reporting;

import com.personalfinance.cards.CardInvoice;
import com.personalfinance.cards.CardInvoiceRepository;
import com.personalfinance.cards.CardService;
import com.personalfinance.cards.CreditCard;
import com.personalfinance.cards.CreditCardRepository;
import com.personalfinance.common.MoneyUtils;
import com.personalfinance.ledger.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

@Service
public class ReportingService {

    private final LedgerTransactionRepository transactionRepository;
    private final CategoryRepository categoryRepository;
    private final LedgerService ledgerService;
    private final CardInvoiceRepository invoiceRepository;
    private final CreditCardRepository cardRepository;
    private final CardService cardService;

    public ReportingService(
            LedgerTransactionRepository transactionRepository,
            CategoryRepository categoryRepository,
            LedgerService ledgerService,
            CardInvoiceRepository invoiceRepository,
            CreditCardRepository cardRepository,
            CardService cardService
    ) {
        this.transactionRepository = transactionRepository;
        this.categoryRepository = categoryRepository;
        this.ledgerService = ledgerService;
        this.invoiceRepository = invoiceRepository;
        this.cardRepository = cardRepository;
        this.cardService = cardService;
    }

    public record CategoryBreakdown(
            UUID categoryId,
            String name,
            String color,
            BigDecimal spent,
            BigDecimal budget,
            BigDecimal percentage,
            String status // OK, WARNING, EXCEEDED, NO_BUDGET
    ) {}

    public record MonthlySummary(
            String month,
            BigDecimal totalIncome,
            BigDecimal totalExpense,
            BigDecimal netResult,
            BigDecimal liquidBalance,
            BigDecimal currentInvoicesTotal,
            int divergenceCount,
            List<CardService.InvoiceView> invoices,
            List<CategoryBreakdown> expensesByCategory,
            List<LedgerService.TransactionView> recentTransactions
    ) {}

    public record MonthlyTrendPoint(
            String month,
            BigDecimal income,
            BigDecimal expense,
            BigDecimal net
    ) {}

    @Transactional(readOnly = true)
    public MonthlySummary getMonthlySummary(String monthStr) {
        YearMonth ym = (monthStr == null || monthStr.isBlank()) ? YearMonth.now() : YearMonth.parse(monthStr);
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();

        List<LedgerTransaction> txs = transactionRepository.findActiveByCompetenceBetween(start, end);
        Map<UUID, Category> categories = new HashMap<>();
        categoryRepository.findAll().forEach(c -> categories.put(c.getId(), c));
        Map<UUID, String> accountNames = ledgerService.loadAccountNames();

        BigDecimal income = MoneyUtils.ZERO;
        BigDecimal expense = MoneyUtils.ZERO;
        Map<UUID, BigDecimal> spentByCat = new HashMap<>();
        BigDecimal uncategorizedExpense = MoneyUtils.ZERO;

        for (LedgerTransaction tx : txs) {
            if (tx.getTransactionType() == TransactionType.INCOME) {
                income = income.add(tx.getAmount());
            } else if (tx.getTransactionType() == TransactionType.EXPENSE) {
                expense = expense.add(tx.getAmount());
                if (tx.getCategoryId() != null && categories.containsKey(tx.getCategoryId())) {
                    spentByCat.merge(tx.getCategoryId(), tx.getAmount(), BigDecimal::add);
                } else {
                    uncategorizedExpense = uncategorizedExpense.add(tx.getAmount());
                }
            }
            // TRANSFER, CARD_PAYMENT, INVESTMENT_CONTRIBUTION/REDEMPTION intentionally excluded from income/expense
        }

        List<CategoryBreakdown> breakdowns = new ArrayList<>();
        for (Category cat : categories.values()) {
            if (cat.getKind() != CategoryKind.EXPENSE || !cat.isActive()) continue;
            BigDecimal spent = MoneyUtils.scale(spentByCat.getOrDefault(cat.getId(), MoneyUtils.ZERO));
            BigDecimal budget = cat.getMonthlyBudget() == null ? null : MoneyUtils.scale(cat.getMonthlyBudget());
            if (spent.compareTo(MoneyUtils.ZERO) == 0 && (budget == null || budget.compareTo(MoneyUtils.ZERO) == 0)) {
                continue;
            }
            BigDecimal pct = MoneyUtils.ZERO;
            String status = "NO_BUDGET";
            if (budget != null && budget.compareTo(MoneyUtils.ZERO) > 0) {
                pct = spent.multiply(new BigDecimal("100"))
                        .divide(budget, 1, RoundingMode.HALF_UP);
                if (pct.compareTo(new BigDecimal("100")) > 0) status = "EXCEEDED";
                else if (pct.compareTo(new BigDecimal("80")) >= 0) status = "WARNING";
                else status = "OK";
            }
            breakdowns.add(new CategoryBreakdown(cat.getId(), cat.getName(), cat.getColor(), spent, budget, pct, status));
        }

        if (uncategorizedExpense.compareTo(MoneyUtils.ZERO) > 0) {
            breakdowns.add(new CategoryBreakdown(
                    null, "Sem categoria", "#94A3B8",
                    MoneyUtils.scale(uncategorizedExpense), null, MoneyUtils.ZERO, "NO_BUDGET"
            ));
        }
        breakdowns.sort((a, b) -> b.spent().compareTo(a.spent()));

        // Invoices for this reference month
        Map<UUID, String> cardNames = new HashMap<>();
        for (CreditCard c : cardRepository.findAll()) {
            cardNames.put(c.getId(), c.getName());
        }
        List<CardInvoice> monthInvoices = invoiceRepository.findByReferenceMonth(ym.toString());
        List<CardService.InvoiceView> invoiceViews = monthInvoices.stream()
                .map(inv -> cardService.toInvoiceView(inv, cardNames.getOrDefault(inv.getCardId(), "Cartão")))
                .toList();
        BigDecimal invoicesTotal = monthInvoices.stream()
                .map(inv -> inv.getConsolidatedTotal() != null ? inv.getConsolidatedTotal() : inv.getCalculatedTotal())
                .reduce(MoneyUtils.ZERO, BigDecimal::add);
        int divergenceCount = (int) monthInvoices.stream().filter(CardInvoice::hasDivergence).count();

        List<LedgerService.TransactionView> recent = txs.stream()
                .limit(10)
                .map(tx -> ledgerService.toTransactionView(tx, accountNames, categories))
                .toList();

        BigDecimal totalIncome = MoneyUtils.scale(income);
        BigDecimal totalExpense = MoneyUtils.scale(expense);
        return new MonthlySummary(
                ym.toString(),
                totalIncome,
                totalExpense,
                MoneyUtils.scale(totalIncome.subtract(totalExpense)),
                ledgerService.totalLiquidBalance(),
                MoneyUtils.scale(invoicesTotal),
                divergenceCount,
                invoiceViews,
                breakdowns,
                recent
        );
    }

    @Transactional(readOnly = true)
    public List<MonthlyTrendPoint> getTrend(int months, String endMonthStr) {
        int safeMonths = Math.min(Math.max(1, months), 12);
        YearMonth end = (endMonthStr == null || endMonthStr.isBlank())
                ? YearMonth.now()
                : YearMonth.parse(endMonthStr);
        YearMonth start = end.minusMonths(safeMonths - 1L);

        List<LedgerTransaction> txs = transactionRepository.findConfirmedByTypesAndCompetenceBetween(
                List.of(TransactionType.INCOME, TransactionType.EXPENSE),
                start.atDay(1),
                end.atEndOfMonth()
        );

        Map<String, BigDecimal> incomeMap = new HashMap<>();
        Map<String, BigDecimal> expenseMap = new HashMap<>();
        for (LedgerTransaction tx : txs) {
            String key = YearMonth.from(tx.getCompetenceDate()).toString();
            if (tx.getTransactionType() == TransactionType.INCOME) {
                incomeMap.merge(key, tx.getAmount(), BigDecimal::add);
            } else {
                expenseMap.merge(key, tx.getAmount(), BigDecimal::add);
            }
        }

        List<MonthlyTrendPoint> points = new ArrayList<>(safeMonths);
        for (int i = 0; i < safeMonths; i++) {
            YearMonth ym = start.plusMonths(i);
            String key = ym.toString();
            BigDecimal inc = MoneyUtils.scale(incomeMap.getOrDefault(key, MoneyUtils.ZERO));
            BigDecimal exp = MoneyUtils.scale(expenseMap.getOrDefault(key, MoneyUtils.ZERO));
            points.add(new MonthlyTrendPoint(key, inc, exp, MoneyUtils.scale(inc.subtract(exp))));
        }
        return points;
    }
}
