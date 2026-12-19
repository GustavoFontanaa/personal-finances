package com.personalfinance.imports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface StatementParser {

    record ImportContext(
            String filename,
            ImportFormat format,
            String bankHint, // NUBANK, CAIXA, OTHER, or null (auto-detect)
            String pdfPassword,
            UUID targetAccountId,
            UUID targetCardId,
            boolean isCardStatement
    ) {}

    record ParsedRow(
            LocalDate date,
            BigDecimal amount, // signed: negative = outflow/expense, positive = inflow/income
            String description,
            String fitId,
            Integer installmentNumber,
            Integer installmentTotal
    ) {}

    record StatementParseResult(
            String detectedBank,
            String referenceMonth,
            BigDecimal statementTotal,
            boolean encryptedPdf,
            List<ParsedRow> rows,
            List<String> warnings
    ) {}

    boolean supports(ImportContext context, byte[] sampleBytes);

    StatementParseResult parse(byte[] content, ImportContext context);

    default int order() {
        return 100;
    }
}
