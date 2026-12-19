package com.personalfinance.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

public final class MoneyUtils {

    public static final BigDecimal ZERO = new BigDecimal("0.00");

    private MoneyUtils() {}

    public static BigDecimal scale(BigDecimal value) {
        if (value == null) return ZERO;
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Parses Brazilian or international currency strings into BigDecimal with scale 2.
     * Examples: "1.234,56" -> 1234.56, "-45,90" -> -45.90, "R$ 120,00 D" -> -120.00, "120.50" -> 120.50
     */
    public static BigDecimal parseAmount(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Valor monetário vazio.");
        }
        String s = raw.trim().toUpperCase()
                .replace("R$", "")
                .replace("\u00A0", "")
                .replace(" ", "");

        boolean forceNegative = false;
        boolean forcePositive = false;

        if (s.endsWith("D") && !s.endsWith("USD")) {
            forceNegative = true;
            s = s.substring(0, s.length() - 1);
        } else if (s.endsWith("C")) {
            forcePositive = true;
            s = s.substring(0, s.length() - 1);
        }

        // Unicode minus sign
        s = s.replace('\u2212', '-');

        if (s.startsWith("(") && s.endsWith(")")) {
            forceNegative = true;
            s = s.substring(1, s.length() - 1);
        }

        int lastComma = s.lastIndexOf(',');
        int lastDot = s.lastIndexOf('.');

        if (lastComma > -1 && lastDot > -1) {
            if (lastComma > lastDot) {
                // Brazilian format: 1.234,56
                s = s.replace(".", "").replace(",", ".");
            } else {
                // US format: 1,234.56
                s = s.replace(",", "");
            }
        } else if (lastComma > -1) {
            // Only comma: treat as decimal separator (Brazilian)
            s = s.replace(",", ".");
        } else if (lastDot > -1) {
            // Single dot: if more than one dot, they are thousands separators
            long dots = s.chars().filter(ch -> ch == '.').count();
            if (dots > 1) {
                s = s.replace(".", "");
            }
        }

        BigDecimal value = scale(new BigDecimal(s));
        if (forceNegative && value.compareTo(ZERO) > 0) {
            return value.negate();
        }
        if (forcePositive && value.compareTo(ZERO) < 0) {
            return value.abs();
        }
        return value;
    }

    /**
     * Splits a total positive amount into N monthly installments so that the sum equals total exactly.
     * Any rounding remainder (in cents) is placed on the first installment.
     */
    public static List<BigDecimal> splitInstallments(BigDecimal totalAmount, int count) {
        if (count < 2) {
            return List.of(scale(totalAmount));
        }
        BigDecimal total = scale(totalAmount.abs());
        BigDecimal divisor = BigDecimal.valueOf(count);
        BigDecimal base = total.divide(divisor, 2, RoundingMode.DOWN);
        BigDecimal remainder = total.subtract(base.multiply(divisor));

        List<BigDecimal> parts = new ArrayList<>(count);
        parts.add(scale(base.add(remainder)));
        for (int i = 1; i < count; i++) {
            parts.add(scale(base));
        }
        return parts;
    }
}
