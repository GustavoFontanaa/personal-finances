package com.personalfinance.imports;

import com.personalfinance.common.MoneyUtils;
import com.personalfinance.common.TextNormalizer;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tolerant OFX parser supporting both SGML (1.x) and XML (2.x),
 * ISO-8859-1 / UTF-8 encodings, and extracting FITID, DTPOSTED, TRNAMT, NAME/MEMO, BALAMT.
 * Works for Caixa Econômica Federal, Nubank, and other Brazilian banks.
 */
@Component
public class OfxStatementParser implements StatementParser {

    private static final Pattern STMTTRN_BLOCK = Pattern.compile(
            "<STMTTRN>(.*?)(?:</STMTTRN>|(?=<STMTTRN>)|(?=</BANKTRANLIST>)|$)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern BALAMT_TAG = Pattern.compile(
            "<BALAMT>\\s*([^<\\r\\n]+)", Pattern.CASE_INSENSITIVE
    );

    @Override
    public int order() {
        return 10;
    }

    @Override
    public boolean supports(ImportContext context, byte[] sampleBytes) {
        if (context.format() == ImportFormat.OFX) {
            return true;
        }
        String name = context.filename() == null ? "" : context.filename().toLowerCase(Locale.ROOT);
        if (name.endsWith(".ofx") || name.endsWith(".qfx")) {
            return true;
        }
        String head = new String(sampleBytes, 0, Math.min(sampleBytes.length, 512), StandardCharsets.ISO_8859_1);
        return head.contains("OFXHEADER") || head.contains("<OFX>");
    }

    @Override
    public StatementParseResult parse(byte[] content, ImportContext context) {
        String text = decodeOfx(content);
        String detectedBank = detectBank(text, context.bankHint());
        List<ParsedRow> rows = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        Matcher blockMatcher = STMTTRN_BLOCK.matcher(text);
        while (blockMatcher.find()) {
            String block = blockMatcher.group(1);
            String dtRaw = extractTag(block, "DTPOSTED");
            String amtRaw = extractTag(block, "TRNAMT");
            String fitId = extractTag(block, "FITID");
            String name = extractTag(block, "NAME");
            String memo = extractTag(block, "MEMO");

            if (dtRaw == null || amtRaw == null) {
                warnings.add("Lançamento OFX ignorado por falta de data ou valor.");
                continue;
            }

            try {
                LocalDate date = parseOfxDate(dtRaw);
                BigDecimal amount = MoneyUtils.parseAmount(amtRaw);
                if (amount.compareTo(MoneyUtils.ZERO) == 0) {
                    continue;
                }
                String description = buildDescription(name, memo);
                Optional<InstallmentDetector.InstallmentInfo> inst = InstallmentDetector.detect(description);
                rows.add(new ParsedRow(
                        date,
                        amount,
                        TextNormalizer.truncate(description, 255),
                        fitId == null || fitId.isBlank() ? null : fitId.trim(),
                        inst.map(InstallmentDetector.InstallmentInfo::number).orElse(null),
                        inst.map(InstallmentDetector.InstallmentInfo::total).orElse(null)
                ));
            } catch (Exception ex) {
                warnings.add("Linha OFX não pôde ser interpretada: " + ex.getMessage());
            }
        }

        if (rows.isEmpty()) {
            warnings.add("Nenhuma transação encontrada no arquivo OFX.");
        }

        BigDecimal statementTotal = null;
        if (context.isCardStatement()) {
            Matcher balMatcher = BALAMT_TAG.matcher(text);
            if (balMatcher.find()) {
                try {
                    statementTotal = MoneyUtils.parseAmount(balMatcher.group(1)).abs();
                } catch (Exception ignored) {}
            }
        }

        String refMonth = rows.isEmpty() ? null : YearMonth.from(rows.getLast().date()).toString();
        return new StatementParseResult(detectedBank, refMonth, statementTotal, false, rows, warnings);
    }

    private String decodeOfx(byte[] content) {
        String headerProbe = new String(content, 0, Math.min(content.length, 600), StandardCharsets.ISO_8859_1);
        String upper = headerProbe.toUpperCase(Locale.ROOT);
        Charset charset = StandardCharsets.UTF_8;
        if (upper.contains("CHARSET:1252") || upper.contains("ENCODING:WINDOWS-1252")
                || upper.contains("ISO-8859-1") || upper.contains("CHARSET:ISO-8859-1")) {
            charset = Charset.forName("windows-1252");
        } else if (!isValidUtf8(content)) {
            charset = StandardCharsets.ISO_8859_1;
        }
        String decoded = new String(content, charset);
        if (decoded.startsWith("\uFEFF")) {
            decoded = decoded.substring(1);
        }
        return decoded;
    }

    private boolean isValidUtf8(byte[] bytes) {
        String s = new String(bytes, StandardCharsets.UTF_8);
        return !s.contains("\uFFFD");
    }

    private String extractTag(String block, String tagName) {
        Pattern p = Pattern.compile("<" + tagName + ">\\s*([^<\\r\\n]+)", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(block);
        if (m.find()) {
            return m.group(1).trim();
        }
        return null;
    }

    private LocalDate parseOfxDate(String raw) {
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.length() < 8) {
            throw new IllegalArgumentException("Data OFX inválida: " + raw);
        }
        int year = Integer.parseInt(digits.substring(0, 4));
        int month = Integer.parseInt(digits.substring(4, 6));
        int day = Integer.parseInt(digits.substring(6, 8));
        return LocalDate.of(year, month, day);
    }

    private String buildDescription(String name, String memo) {
        boolean hasName = name != null && !name.isBlank();
        boolean hasMemo = memo != null && !memo.isBlank();
        if (hasName && hasMemo) {
            if (memo.toUpperCase(Locale.ROOT).contains(name.toUpperCase(Locale.ROOT))) {
                return memo.trim();
            }
            return name.trim() + " - " + memo.trim();
        }
        if (hasMemo) return memo.trim();
        if (hasName) return name.trim();
        return "Lançamento sem descrição";
    }

    private String detectBank(String text, String hint) {
        if (hint != null && !hint.isBlank()) return hint.toUpperCase(Locale.ROOT);
        String upper = text.toUpperCase(Locale.ROOT);
        if (upper.contains("NUBANK") || upper.contains("NU PAGAMENTOS") || upper.contains("<BANKID>0260") || upper.contains("<BANKID>260")) {
            return "NUBANK";
        }
        if (upper.contains("CAIXA ECONOMICA") || upper.contains("CEF") || upper.contains("<BANKID>0104") || upper.contains("<BANKID>104")) {
            return "CAIXA";
        }
        return "OTHER";
    }
}
