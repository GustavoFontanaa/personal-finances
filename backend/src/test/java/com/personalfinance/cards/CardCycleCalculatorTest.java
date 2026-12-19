package com.personalfinance.cards;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;

class CardCycleCalculatorTest {

    @Test
    void purchaseBeforeClosingGoesToCurrentCycle() {
        // Closes day 25, due day 5 of next month
        var cycle = CardCycleCalculator.forPurchaseDate(LocalDate.of(2026, 11, 10), 25, 5);
        assertThat(cycle.closingDate()).isEqualTo(LocalDate.of(2026, 11, 25));
        assertThat(cycle.dueDate()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(cycle.referenceMonth()).isEqualTo(YearMonth.of(2026, 12));
    }

    @Test
    void purchaseOnOrAfterClosingRollsToNextCycle() {
        var cycle = CardCycleCalculator.forPurchaseDate(LocalDate.of(2026, 11, 25), 25, 5);
        assertThat(cycle.closingDate()).isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(cycle.dueDate()).isEqualTo(LocalDate.of(2027, 1, 5));
        assertThat(cycle.referenceMonth()).isEqualTo(YearMonth.of(2027, 1));
    }

    @Test
    void clampsDayInFebruary() {
        var cycle = CardCycleCalculator.forReferenceMonth(YearMonth.of(2026, 2), 31, 10);
        assertThat(cycle.closingDate()).isEqualTo(LocalDate.of(2026, 1, 31));
        assertThat(cycle.dueDate()).isEqualTo(LocalDate.of(2026, 2, 10));
    }
}
