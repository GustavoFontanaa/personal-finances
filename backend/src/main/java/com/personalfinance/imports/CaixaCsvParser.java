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
 * Parses Caixa Econômica Federal (and generic Brazilian semicolon/comma) CSV exports.
 * Supports headers such as:
 *   Data_Mov;Nr_Doc;Historico;Valor;Deb_Cred
 *   Data;Descrição;Valor
 */
@Component
public class CaixaCsvParser implements StatementParser {

    private static final DateTimeFormatter BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter COMPACT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE;

    @Override
    public int order() {
        return 50; // Fallback CSV parser after Nubank-specific headers
    }

    @Override
    public boolean supports(ImportContext context, byte[] sampleBytes) {
        if (context.format() == ImportFormat.CSV) {
            return true;
        }
        String name = context.filename() == null ? "" : context.filename().toLowerCase(Locale.ROOT);
        return name.endsWith(".csv") || name.endsWith(".txt");
    }

    @Override
    public StatementParseResult parse(byte[] content, ImportContext context) {
        String text = decode(content);
        List<ParsedRow> rows = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        // Skip possible bank metadata lines before the actual header row
        String[] allLines = text.split("\\r?\\n");
        int headerLineIdx = findHeaderLineIndex(allLines);
        if (headerLineIdx < 0) {
            warnings.add("Cabeçalho do CSV não reconhecido. Verifique se contém colunas de data, descrição e valor.");
            return new StatementParseResult(resolveBank(context), null, null, false, rows, warnings);
        }

        String headerLine = allLines[headerLineIdx];
        char delimiter = countChar(headerLine, ';') >= countChar(headerLine, ',') ? ';' : ',';
        String csvBody = String.join("\n", Arrays.copyOfRange(allLines, headerLineIdx, allLines.length));

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setDelimiter(delimiter)
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .build();

        try (CSVParser parser = format.parse(new StringReader(csvBody))) {
            Map<String, Integer> headers = normalizeHeaders(parser.getHeaderMap());
            Integer dateIdx = findColumn(headers, "data_mov", "data mov.", "data mov", "data", "date");
            Integer descIdx = findColumn(headers, "historico", "descricao", "lancamento", "estabelecimento", "title", "memo");
            Integer valIdx = findColumn(headers, "valor", "amount", "value");
            Integer dcIdx = findColumn(headers, "deb_cred", "deb/cred", "d/c", "tipo");
            Integer docIdx = findColumn(headers, "nr_doc", "nr. doc", "documento", "id", "fitid");

            if (dateIdx == null || descIdx == null || valIdx == null) {
                warnings.add("Colunas obrigatórias (Data, Descrição e Valor) não encontradas no CSV.");
                return new StatementParseResult(resolveBank(context), null, null, false, rows, warnings);
            }

            for (CSVRecord record : parser) {
                try {
                    if (record.size() <= Math.max(dateIdx, Math.max(descIdx, valIdx))) {
                        continue;
                    }
                    String rawDate = record.get(dateIdx).trim();
                    String desc = record.get(descIdx).trim();
                    String rawVal = record.get(valIdx).trim();
                    if (rawDate.isEmpty() || rawVal.isEmpty()) continue;

                    String normDesc = TextNormalizer.normalizeDescription(desc);
                    if (normDesc.startsWith("SALDO ANTERIOR") || normDesc.startsWith("SALDO ATUAL")
                            || normDesc.startsWith("SALDO DO DIA") || normDesc.startsWith("TOTAL")) {
                        continue;
                    }

                    LocalDate date = parseDate(rawDate);
                    BigDecimal amount = MoneyUtils.parseAmount(rawVal);

                    if (dcIdx != null && record.size() > dcIdx) {
                        String dc = record.get(dcIdx).trim().toUpperCase(Locale.ROOT);
                        if ((dc.equals("D") || dc.startsWith("DEB")) && amount.compareTo(MoneyUtils.ZERO) > 0) {
                            amount = amount.negate();
                        } else if ((dc.equals("C") || dc.startsWith("CRED")) && amount.compareTo(MoneyUtils.ZERO) < 0) {
                            amount = amount.abs();
                        }
                    } else if (context.isCardStatement() && amount.compareTo(MoneyUtils.ZERO) > 0) {
                        // Most credit card CSVs show purchases as positive numbers
                        amount = amount.negate();
                    }

                    if (amount.compareTo(MoneyUtils.ZERO) == 0) continue;

                    String fitId = (docIdx != null && record.size() > docIdx && !record.get(docIdx).isBlank())
                            ? record.get(docIdx).trim()
                            : null;
                    // Caixa often puts "000000" for doc number; don't use placeholder as unique FITID
                    if (fitId != null && fitId.matches("^0+$")) {
                        fitId = null;
                    }

                    Optional<InstallmentDetector.InstallmentInfo> inst = InstallmentDetector.detect(desc);
                    rows.add(new ParsedRow(
                            date,
                            amount,
                            TextNormalizer.truncate(desc, 255),
                            fitId,
                            inst.map(InstallmentDetector.InstallmentInfo::number).orElse(null),
                            inst.map(InstallmentDetector.InstallmentInfo::total).orElse(null)
                    ));
                } catch (Exception ex) {
                    warnings.add("Linha " + record.getRecordNumber() + " ignorada: " + ex.getMessage());
                }
            }
        } catch (Exception ex) {
            warnings.add("Erro ao processar CSV: " + ex.getMessage());
        }

        String refMonth = rows.isEmpty() ? null : YearMonth.from(rows.getLast().date()).toString();
        return new StatementParseResult(resolveBank(context), refMonth, null, false, rows, warnings);
    }

    private int findHeaderLineIndex(String[] lines) {
        int limit = Math.min(lines.length, 15);
        for (int i = 0; i < limit; i++) {
            String norm = TextNormalizer.normalizeDescription(lines[i].replace(';', ' ').replace(',', ' '));
            if (norm.contains("DATA") && (norm.contains("VALOR") || norm.contains("AMOUNT"))
                    && (norm.contains("HISTORICO") || norm.contains("DESCRICAO") || norm.contains("LANCAMENTO")
                    || norm.contains("ESTABELECIMENTO") || norm.contains("TITLE"))) {
                return i;
            }
        }
        return lines.length > 0 ? 0 : -1;
    }

    private Integer findColumn(Map<String, Integer> headers, String... candidates) {
        for (String c : candidates) {
            String norm = TextNormalizer.normalizeDescription(c);
            for (Map.Entry<String, Integer> e : headers.entrySet()) {
                if (e.getKey().equals(norm) || e.getKey().contains(norm)) {
                    return e.getValue();
                }
            }
        }
        return null;
    }

    private Map<String, Integer> normalizeHeaders(Map<String, Integer> raw) {
        Map<String, Integer> out = new LinkedHashMap<>();
        raw.forEach((k, v) -> out.put(
                TextNormalizer.normalizeDescription(k.replace("\uFEFF", "").replace("\"", "")),
                v
        ));
        return out;
    }

    private LocalDate parseDate(String raw) {
        String s = raw.replace("\"", "").trim();
        if (s.matches("\\d{2}/\\d{2}/\\d{4}")) return LocalDate.parse(s, BR);
        if (s.matches("\\d{8}")) return LocalDate.parse(s, COMPACT);
        if (s.matches("\\d{4}-\\d{2}-\\d{2}")) return LocalDate.parse(s, ISO);
        throw new IllegalArgumentException("Data inválida: " + s);
    }

    private int countChar(String s, char target) {
        int count = 0;
        for (char c : s.toCharArray()) {
            if (c == target) count++;
        }
        return count;
    }

    private String decode(byte[] content) {
        String s = new String(content, StandardCharsets.UTF_8);
        if (s.contains("\uFFFD")) {
            s = new String(content, StandardCharsets.ISO_8859_1);
        }
        return s.startsWith("\uFEFF") ? s.substring(1) : s;
    }

    private String resolveBank(ImportContext context) {
        if (context.bankHint() != null && !context.bankHint().isBlank()) {
            return context.bankHint().toUpperCase(Locale.ROOT);
        }
        String name = context.filename() == null ? "" : context.filename().toLowerCase(Locale.ROOT);
        if (name.contains("caixa") || name.contains("cef")) return "CAIXA";
        if (name.contains("nubank") || name.contains("nu_")) return "NUBANK";
        return "CAIXA";
    }
}
