package com.personalfinance.common;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MoneyUtilsTest {

    @Test
    void parsesBrazilianAndInternationalFormats() {
        assertThat(MoneyUtils.parseAmount("1.234,56")).isEqualByComparingTo("1234.56");
        assertThat(MoneyUtils.parseAmount("-45,90")).isEqualByComparingTo("-45.90");
        assertThat(MoneyUtils.parseAmount("R$ 120,00 D")).isEqualByComparingTo("-120.00");
        assertThat(MoneyUtils.parseAmount("R$ 500,00 C")).isEqualByComparingTo("500.00");
        assertThat(MoneyUtils.parseAmount("1,234.56")).isEqualByComparingTo("1234.56");
        assertThat(MoneyUtils.parseAmount("120.50")).isEqualByComparingTo("120.50");
        assertThat(MoneyUtils.parseAmount("(89,90)")).isEqualByComparingTo("-89.90");
    }

    @Test
    void splitsInstallmentsWithExactSum() {
        List<BigDecimal> parts = MoneyUtils.splitInstallments(new BigDecimal("100.00"), 3);
        assertThat(parts).containsExactly(
                new BigDecimal("33.34"),
                new BigDecimal("33.33"),
                new BigDecimal("33.33")
        );
        BigDecimal sum = parts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sum).isEqualByComparingTo("100.00");
    }
}
