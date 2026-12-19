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
 * Parses Nubank checking account CSV exports:
 *   Data,Valor,Identificador,Descrição
 */
@Component
public class NubankAccountCsvParser implements StatementParser {

    private static final DateTimeFormatter BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE;

    @Override
    public int order() {
        return 25;
    }

    @Override
    public boolean supports(ImportContext context, byte[] sampleBytes) {
        if (context.format() != ImportFormat.CSV) {
            return false;
        }
        String first = firstLine(sampleBytes).toLowerCase(Locale.ROOT);
        return first.contains("identificador") && first.contains("valor") && first.contains("data");
    }

    @Override
    public StatementParseResult parse(byte[] content, ImportContext context) {
        String text = decode(content);
        List<ParsedRow> rows = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        char delimiter = text.indexOf(';') > -1 && text.indexOf(';') < text.indexOf('\n') ? ';' : ',';
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setDelimiter(delimiter)
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .build();

        try (CSVParser parser = format.parse(new StringReader(text))) {
            Map<String, Integer> headers = normalizeHeaders(parser.getHeaderMap());
            int dateIdx = headers.getOrDefault("data", 0);
            int valIdx = headers.getOrDefault("valor", 1);
            int idIdx = headers.getOrDefault("identificador", 2);
            int descIdx = headers.getOrDefault("descricao", headers.getOrDefault("descrição", 3));

            for (CSVRecord record : parser) {
                try {
                    LocalDate date = parseDate(record.get(dateIdx));
                    BigDecimal amount = MoneyUtils.parseAmount(record.get(valIdx));
                    if (amount.compareTo(MoneyUtils.ZERO) == 0) continue;

                    String fitId = record.size() > idIdx ? record.get(idIdx) : null;
                    String desc = record.size() > descIdx ? record.get(descIdx) : "Lançamento Nubank";
                    Optional<InstallmentDetector.InstallmentInfo> inst = InstallmentDetector.detect(desc);
                    rows.add(new ParsedRow(
                            date,
                            amount,
                            TextNormalizer.truncate(desc, 255),
                            (fitId == null || fitId.isBlank()) ? null : fitId.trim(),
                            inst.map(InstallmentDetector.InstallmentInfo::number).orElse(null),
                            inst.map(InstallmentDetector.InstallmentInfo::total).orElse(null)
                    ));
                } catch (Exception ex) {
                    warnings.add("Linha " + record.getRecordNumber() + " ignorada: " + ex.getMessage());
                }
            }
        } catch (Exception ex) {
            warnings.add("Erro ao ler CSV da conta Nubank: " + ex.getMessage());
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
        Map<String, Integer> out = new HashMap<>();
        raw.forEach((k, v) -> out.put(k.replace("\uFEFF", "").trim().toLowerCase(Locale.ROOT), v));
        return out;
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
