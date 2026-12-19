package com.personalfinance.cards;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Computes invoice reference month (due month), closing date and due date
 * safely across month boundaries and short months (e.g. February).
 */
public final class CardCycleCalculator {

    private CardCycleCalculator() {}

    public record CycleDates(YearMonth referenceMonth, LocalDate closingDate, LocalDate dueDate) {}

    public static CycleDates forPurchaseDate(LocalDate purchaseDate, int closingDay, int dueDay) {
        YearMonth purchaseMonth = YearMonth.from(purchaseDate);
        LocalDate closingInPurchaseMonth = clampDay(purchaseMonth, closingDay);

        // Purchases strictly before closing date belong to the cycle closing this month;
        // purchases on or after closing date roll to next month's closing cycle.
        YearMonth closingMonth = purchaseDate.isBefore(closingInPurchaseMonth)
                ? purchaseMonth
                : purchaseMonth.plusMonths(1);

        return forClosingMonth(closingMonth, closingDay, dueDay);
    }

    public static CycleDates forReferenceMonth(YearMonth referenceMonth, int closingDay, int dueDay) {
        // Reference month is the due date month (how Brazilians refer to credit card bills).
        YearMonth closingMonth = (dueDay <= closingDay) ? referenceMonth.minusMonths(1) : referenceMonth;
        LocalDate closingDate = clampDay(closingMonth, closingDay);
        LocalDate dueDate = clampDay(referenceMonth, dueDay);
        return new CycleDates(referenceMonth, closingDate, dueDate);
    }

    private static CycleDates forClosingMonth(YearMonth closingMonth, int closingDay, int dueDay) {
        LocalDate closingDate = clampDay(closingMonth, closingDay);
        YearMonth dueMonth = (dueDay <= closingDay) ? closingMonth.plusMonths(1) : closingMonth;
        LocalDate dueDate = clampDay(dueMonth, dueDay);
        return new CycleDates(dueMonth, closingDate, dueDate);
    }

    public static LocalDate clampDay(YearMonth ym, int day) {
        int clamped = Math.min(Math.max(1, day), ym.lengthOfMonth());
        return ym.atDay(clamped);
    }
}
