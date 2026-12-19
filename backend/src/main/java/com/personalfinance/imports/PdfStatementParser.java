package com.personalfinance.imports;

import com.personalfinance.common.ApiException;
import com.personalfinance.common.MoneyUtils;
import com.personalfinance.common.TextNormalizer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * In-memory PDF statement & credit card invoice parser powered by Apache PDFBox 3.x.
 * Supports optional password decryption strictly in memory (neither bytes nor password are stored).
 * Handles Nubank, Caixa Econômica Federal, and generic Brazilian statement line patterns.
 */
@Component
public class PdfStatementParser implements StatementParser {

    private static final Map<String, Integer> PT_MONTHS = Map.ofEntries(
            Map.entry("JAN", 1), Map.entry("FEV", 2), Map.entry("MAR", 3),
            Map.entry("ABR", 4), Map.entry("MAI", 5), Map.entry("JUN", 6),
            Map.entry("JUL", 7), Map.entry("AGO", 8), Map.entry("SET", 9),
            Map.entry("OUT", 10), Map.entry("NOV", 11), Map.entry("DEZ", 12)
    );

    // Ex.: "15/12/2026 SUPERMERCADO ABC -125,40" or "15/12/2026 PIX ENVIADO 200,00 D"
    private static final Pattern FULL_DATE_LINE = Pattern.compile(
            "^(\\d{2})/(\\d{2})/(\\d{4})\\s+(.+?)\\s+(?:R\\$\\s*)?([\\-\u2212+]?[\\d\\.]+,\\d{2})(?:\\s*([CD]))?\\s*$",
            Pattern.CASE_INSENSITIVE
    );

    // Ex.: "12 NOV iFood *Restaurante 45,90" (Nubank invoice style)
    private static final Pattern NUBANK_DATE_LINE = Pattern.compile(
            "^(\\d{2})\\s+(JAN|FEV|MAR|ABR|MAI|JUN|JUL|AGO|SET|OUT|NOV|DEZ)\\s+(.+?)\\s+(?:R\\$\\s*)?([\\-\u2212+]?[\\d\\.]+,\\d{2})\\s*$",
            Pattern.CASE_INSENSITIVE
    );

    // Ex.: "12/11 LOJA EXEMPLO - Parcela 2/6 R$ 150,00"
    private static final Pattern SHORT_DATE_LINE = Pattern.compile(
            "^(\\d{2})/(\\d{2})\\s+(.+?)\\s+(?:R\\$\\s*)?([\\-\u2212+]?[\\d\\.]+,\\d{2})(?:\\s*([CD]))?\\s*$",
            Pattern.CASE_INSENSITIVE
    );

    // Official invoice total extraction
    private static final Pattern TOTAL_PATTERN = Pattern.compile(
            "(?:TOTAL\\s+DA\\s+FATURA|VALOR\\s+TOTAL\\s+DA\\s+FATURA|TOTAL\\s+A\\s+PAGAR|SALDO\\s+DO\\s+PER[IÍ]ODO)\\s*[:\\-]?\\s*(?:R\\$\\s*)?([\\d\\.]+,\\d{2})",
            Pattern.CASE_INSENSITIVE
    );

    // Reference month / due date hints
    private static final Pattern DUE_DATE_PATTERN = Pattern.compile(
            "(?:VENCIMENTO|VENC\\.?)\\s*[:\\-]?\\s*(\\d{2})/(\\d{2})/(\\d{4})",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern SKIP_DESCRIPTIONS = Pattern.compile(
            "^(SALDO ANTERIOR|SALDO DO DIA|SALDO ATUAL|SALDO FINAL|SALDO DISPONIVEL|TOTAL DE |SUBTOTAL|PAGAMENTO MINIMO|LIMITE TOTAL|LIMITE DISPONIVEL|JUROS DE MORA|MULTA POR ATRASO)",
            Pattern.CASE_INSENSITIVE
    );

    @Override
    public int order() {
        return 60;
    }

    @Override
    public boolean supports(ImportContext context, byte[] sampleBytes) {
        if (context.format() == ImportFormat.PDF) {
            return true;
        }
        String name = context.filename() == null ? "" : context.filename().toLowerCase(Locale.ROOT);
        if (name.endsWith(".pdf")) {
            return true;
        }
        return sampleBytes.length >= 4
                && sampleBytes[0] == '%' && sampleBytes[1] == 'P'
                && sampleBytes[2] == 'D' && sampleBytes[3] == 'F';
    }

    @Override
    public StatementParseResult parse(byte[] content, ImportContext context) {
        boolean encrypted = false;
        String extractedText;

        String password = context.pdfPassword() == null ? "" : context.pdfPassword();
        try (PDDocument document = Loader.loadPDF(content, password)) {
            encrypted = document.isEncrypted();
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            extractedText = stripper.getText(document);
        } catch (InvalidPasswordException ex) {
            throw ApiException.badRequest(
                    password.isBlank()
                            ? "Este PDF está protegido por senha. Informe a senha do arquivo para continuar."
                            : "Senha incorreta para abrir este PDF. Verifique e tente novamente."
            );
        } catch (IOException ex) {
            throw ApiException.badRequest("Não foi possível ler o arquivo PDF. Verifique se o arquivo não está corrompido.");
        }

        return parseExtractedText(extractedText, context, encrypted);
    }

    /**
     * Exposed as package-private for clean unit testing with anonymized text fixtures.
     */
    StatementParseResult parseExtractedText(String text, ImportContext context, boolean encrypted) {
        List<ParsedRow> rows = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        String detectedBank = detectBank(text, context.bankHint());
        YearMonth inferredMonth = detectReferenceMonth(text);
        int inferredYear = inferredMonth != null ? inferredMonth.getYear() : LocalDate.now().getYear();
        BigDecimal statementTotal = extractStatementTotal(text);

        String[] lines = text.split("\\r?\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim().replaceAll("\\s{2,}", " ");
            if (line.length() < 8) continue;

            ParsedRow row = tryParseLine(line, inferredYear, inferredMonth, context.isCardStatement());
            if (row != null) {
                rows.add(row);
            }
        }

        if (rows.isEmpty()) {
            warnings.add("Nenhum lançamento foi identificado automaticamente neste PDF. "
                    + "Prefira exportar em OFX ou CSV quando disponível, ou revise o layout do banco.");
        } else {
            warnings.add("Revise os lançamentos lidos do PDF com atenção antes de confirmar a importação.");
        }

        String refMonthStr = inferredMonth != null
                ? inferredMonth.toString()
                : (rows.isEmpty() ? null : YearMonth.from(rows.getLast().date()).toString());

        return new StatementParseResult(detectedBank, refMonthStr, statementTotal, encrypted, rows, warnings);
    }

    private ParsedRow tryParseLine(String line, int inferredYear, YearMonth inferredMonth, boolean isCardStatement) {
        // 1. Full date dd/MM/yyyy
        Matcher m1 = FULL_DATE_LINE.matcher(line);
        if (m1.matches()) {
            int day = Integer.parseInt(m1.group(1));
            int month = Integer.parseInt(m1.group(2));
            int year = Integer.parseInt(m1.group(3));
            return buildRow(safeDate(year, month, day), m1.group(4), m1.group(5), m1.group(6), isCardStatement);
        }

        // 2. Nubank invoice date dd MMM
        Matcher m2 = NUBANK_DATE_LINE.matcher(line);
        if (m2.matches()) {
            int day = Integer.parseInt(m2.group(1));
            int month = PT_MONTHS.get(m2.group(2).toUpperCase(Locale.ROOT));
            int year = inferYearForMonth(month, inferredYear, inferredMonth);
            return buildRow(safeDate(year, month, day), m2.group(3), m2.group(4), null, true);
        }

        // 3. Short date dd/MM
        Matcher m3 = SHORT_DATE_LINE.matcher(line);
        if (m3.matches()) {
            int day = Integer.parseInt(m3.group(1));
            int month = Integer.parseInt(m3.group(2));
            if (month < 1 || month > 12 || day < 1 || day > 31) return null;
            int year = inferYearForMonth(month, inferredYear, inferredMonth);
            return buildRow(safeDate(year, month, day), m3.group(3), m3.group(4), m3.group(5), isCardStatement);
        }

        return null;
    }

    private ParsedRow buildRow(LocalDate date, String rawDesc, String rawAmount, String dcFlag, boolean isCardStatement) {
        if (date == null) return null;
        String desc = rawDesc.trim();
        String norm = TextNormalizer.normalizeDescription(desc);
        if (norm.isBlank() || SKIP_DESCRIPTIONS.matcher(norm).find()) {
            return null;
        }

        BigDecimal amount = MoneyUtils.parseAmount(rawAmount);
        if (dcFlag != null && !dcFlag.isBlank()) {
            if (dcFlag.equalsIgnoreCase("D") && amount.compareTo(MoneyUtils.ZERO) > 0) {
                amount = amount.negate();
            } else if (dcFlag.equalsIgnoreCase("C") && amount.compareTo(MoneyUtils.ZERO) < 0) {
                amount = amount.abs();
            }
        } else if (isCardStatement && amount.compareTo(MoneyUtils.ZERO) > 0) {
            boolean looksLikePaymentOrRefund = norm.contains("PAGAMENTO RECEBIDO")
                    || norm.contains("ESTORNO")
                    || norm.contains("CREDITO EM FATURA")
                    || norm.contains("DESCONTO");
            if (!looksLikePaymentOrRefund) {
                amount = amount.negate();
            }
        }

        if (amount.compareTo(MoneyUtils.ZERO) == 0) return null;

        Optional<InstallmentDetector.InstallmentInfo> inst = InstallmentDetector.detect(desc);
        return new ParsedRow(
                date,
                amount,
                TextNormalizer.truncate(desc, 255),
                null,
                inst.map(InstallmentDetector.InstallmentInfo::number).orElse(null),
                inst.map(InstallmentDetector.InstallmentInfo::total).orElse(null)
        );
    }

    private int inferYearForMonth(int txMonth, int baseYear, YearMonth refMonth) {
        if (refMonth != null && txMonth > refMonth.getMonthValue() + 1) {
            // e.g., January invoice containing December purchases
            return refMonth.getYear() - 1;
        }
        return baseYear;
    }

    private LocalDate safeDate(int year, int month, int day) {
        try {
            return LocalDate.of(year, month, day);
        } catch (Exception ex) {
            return null;
        }
    }

    private BigDecimal extractStatementTotal(String text) {
        Matcher m = TOTAL_PATTERN.matcher(text);
        if (m.find()) {
            try {
                return MoneyUtils.parseAmount(m.group(1)).abs();
            } catch (Exception ignored) {}
        }
        return null;
    }

    private YearMonth detectReferenceMonth(String text) {
        Matcher m = DUE_DATE_PATTERN.matcher(text);
        if (m.find()) {
            try {
                int month = Integer.parseInt(m.group(2));
                int year = Integer.parseInt(m.group(3));
                return YearMonth.of(year, month);
            } catch (Exception ignored) {}
        }
        return null;
    }

    private String detectBank(String text, String hint) {
        if (hint != null && !hint.isBlank()) return hint.toUpperCase(Locale.ROOT);
        String upper = text.toUpperCase(Locale.ROOT);
        if (upper.contains("NUBANK") || upper.contains("NU PAGAMENTOS") || upper.contains("ROXINHO")) {
            return "NUBANK";
        }
        if (upper.contains("CAIXA ECONOMICA") || upper.contains("CAIXA ECONÔMICA") || upper.contains("CARTÕES CAIXA")) {
            return "CAIXA";
        }
        return "OTHER";
    }
}
