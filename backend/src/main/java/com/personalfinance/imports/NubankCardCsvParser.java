package com.personalfinance.imports;

import com.personalfinance.common.MoneyUtils;
import com.personalfinance.common.TextNormalizer;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Parses Nubank credit card CSV exports:
 *   date,title,amount   OR   date,category,title,amount
 * In Nubank card CSV, purchases are positive numbers and payments/refunds are negative,
 * so we negate amounts to match our internal convention (negative = expense/outflow).
 */
@Component
public class NubankCardCsvParser implements StatementParser {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Override
    public int order() {
        return 20;
    }

    @Override
    public boolean supports(ImportContext context, byte[] sampleBytes) {
        if (context.format() != ImportFormat.CSV) {
            return false;
        }
        String firstLine = firstLine(sampleBytes).toLowerCase(Locale.ROOT);
        return firstLine.contains("date") && firstLine.contains("title") && firstLine.contains("amount");
    }

    @Override
    public StatementParseResult parse(byte[] content, ImportContext context) {
        String text = decode(content);
        List<ParsedRow> rows = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        BigDecimal purchaseSum = MoneyUtils.ZERO;

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .build();

        try (CSVParser parser = format.parse(new StringReader(text))) {
            Map<String, Integer> headerMap = normalizeHeaders(parser.getHeaderMap());
            int dateIdx = headerMap.getOrDefault("date", 0);
            int titleIdx = headerMap.getOrDefault("title", headerMap.containsKey("category") ? 2 : 1);
            int amountIdx = headerMap.getOrDefault("amount", headerMap.size() - 1);

            for (CSVRecord record : parser) {
                try {
                    LocalDate date = parseDate(record.get(dateIdx));
                    String title = record.get(titleIdx);
                    BigDecimal rawAmount = MoneyUtils.parseAmount(record.get(amountIdx));
                    if (rawAmount.compareTo(MoneyUtils.ZERO) == 0) continue;

                    // Nubank card CSV: positive = purchase (expense), negative = payment/estorno
                    BigDecimal signed = rawAmount.negate();
                    if (rawAmount.compareTo(MoneyUtils.ZERO) > 0) {
                        purchaseSum = purchaseSum.add(rawAmount);
                    }

                    Optional<InstallmentDetector.InstallmentInfo> inst = InstallmentDetector.detect(title);
                    rows.add(new ParsedRow(
                            date,
                            signed,
                            TextNormalizer.truncate(title, 255),
                            null,
                            inst.map(InstallmentDetector.InstallmentInfo::number).orElse(null),
                            inst.map(InstallmentDetector.InstallmentInfo::total).orElse(null)
                    ));
                } catch (Exception ex) {
                    warnings.add("Linha " + record.getRecordNumber() + " ignorada: " + ex.getMessage());
                }
            }
        } catch (Exception ex) {
            warnings.add("Erro ao ler CSV da fatura Nubank: " + ex.getMessage());
        }

        String refMonth = rows.isEmpty() ? null : YearMonth.from(rows.getLast().date()).toString();
        return new StatementParseResult("NUBANK", refMonth, null, false, rows, warnings);
    }

    private LocalDate parseDate(String raw) {
        String s = raw.trim();
        if (s.contains("/")) return LocalDate.parse(s, BR);
        return LocalDate.parse(s, ISO);
    }

    private Map<String, Integer> normalizeHeaders(Map<String, Integer> raw) {
        Map<String, Integer> normalized = new HashMap<>();
        raw.forEach((k, v) -> normalized.put(k.replace("\uFEFF", "").trim().toLowerCase(Locale.ROOT), v));
        return normalized;
    }

    private String decode(byte[] content) {
        String s = new String(content, StandardCharsets.UTF_8);
        if (s.contains("\uFFFD")) {
            s = new String(content, StandardCharsets.ISO_8859_1);
        }
        return s.startsWith("\uFEFF") ? s.substring(1) : s;
    }

    private String firstLine(byte[] sampleBytes) {
        String s = new String(sampleBytes, 0, Math.min(sampleBytes.length, 300), StandardCharsets.UTF_8);
        s = s.replace("\uFEFF", "");
        int nl = s.indexOf('\n');
        return nl >= 0 ? s.substring(0, nl) : s;
    }
}
