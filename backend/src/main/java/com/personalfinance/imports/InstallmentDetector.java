package com.personalfinance.imports;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Detects Brazilian installment patterns inside transaction descriptions
 * such as "PARC 03/10", "PARCELA 3 DE 10", "LOJA XYZ 03/10", avoiding date false positives.
 */
public final class InstallmentDetector {

    private static final Pattern EXPLICIT_PATTERN = Pattern.compile(
            "(?:PARC(?:ELA)?\\.?\\s*)(\\d{1,2})\\s*(?:/|DE)\\s*(\\d{1,2})(?!\\d)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern COMPACT_PATTERN = Pattern.compile(
            "(?:^|[\\s\\-(])(\\d{1,2})/(\\d{1,2})(?:[\\s\\-)]|$)"
    );

    private InstallmentDetector() {}

    public record InstallmentInfo(int number, int total) {}

    public static Optional<InstallmentInfo> detect(String description) {
        if (description == null || description.isBlank()) {
            return Optional.empty();
        }
        Matcher explicit = EXPLICIT_PATTERN.matcher(description);
        if (explicit.find()) {
            return validate(explicit.group(1), explicit.group(2), true);
        }

        Matcher compact = COMPACT_PATTERN.matcher(description);
        Optional<InstallmentInfo> candidate = Optional.empty();
        while (compact.find()) {
            Optional<InstallmentInfo> valid = validate(compact.group(1), compact.group(2), false);
            if (valid.isPresent()) {
                // Keep the last valid installment-looking pair in the description
                candidate = valid;
            }
        }
        return candidate;
    }

    private static Optional<InstallmentInfo> validate(String numStr, String totalStr, boolean explicit) {
        int num = Integer.parseInt(numStr);
        int total = Integer.parseInt(totalStr);
        if (num < 1 || total < 2 || total > 60 || num > total) {
            return Optional.empty();
        }
        // Heuristic to skip common calendar dates like 12/05 or 01/12 when not prefixed with PARC
        if (!explicit && total == 12 && num > 12) {
            return Optional.empty();
        }
        if (!explicit && numStr.length() == 2 && totalStr.length() == 2) {
            int maybeMonth = total;
            // Dates are frequently dd/mm where dd <= 31 and mm <= 12; avoid misclassifying e.g. 05/12
            if (maybeMonth <= 12 && num <= 31 && total <= 12) {
                return Optional.empty();
            }
        }
        return Optional.of(new InstallmentInfo(num, total));
    }
}
