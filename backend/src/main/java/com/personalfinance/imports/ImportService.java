package com.personalfinance.imports;

import com.personalfinance.cards.CardInvoice;
import com.personalfinance.cards.CardService;
import com.personalfinance.cards.CreditCard;
import com.personalfinance.cards.CreditCardRepository;
import com.personalfinance.common.ApiException;
import com.personalfinance.common.MoneyUtils;
import com.personalfinance.common.TextNormalizer;
import com.personalfinance.ledger.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class ImportService {

    private final ImportBatchRepository batchRepository;
    private final ImportFileRepository fileRepository;
    private final ParsedTransactionRepository parsedRepository;
    private final StatementParserRegistry parserRegistry;
    private final CategorizationRuleService ruleService;
    private final AccountRepository accountRepository;
    private final CreditCardRepository cardRepository;
    private final CardService cardService;
    private final LedgerTransactionRepository ledgerRepository;
    private final CategoryRepository categoryRepository;

    public ImportService(
            ImportBatchRepository batchRepository,
            ImportFileRepository fileRepository,
            ParsedTransactionRepository parsedRepository,
            StatementParserRegistry parserRegistry,
            CategorizationRuleService ruleService,
            AccountRepository accountRepository,
            CreditCardRepository cardRepository,
            CardService cardService,
            LedgerTransactionRepository ledgerRepository,
            CategoryRepository categoryRepository
    ) {
        this.batchRepository = batchRepository;
        this.fileRepository = fileRepository;
        this.parsedRepository = parsedRepository;
        this.parserRegistry = parserRegistry;
        this.ruleService = ruleService;
        this.accountRepository = accountRepository;
        this.cardRepository = cardRepository;
        this.cardService = cardService;
        this.ledgerRepository = ledgerRepository;
        this.categoryRepository = categoryRepository;
    }

    public record UploadFileMeta(
            UUID targetAccountId,
            UUID targetCardId,
            String bankHint,
            String pdfPassword
    ) {}

    public record StagingRowView(
            UUID id,
            UUID importFileId,
            String filename,
            UUID accountId,
            UUID cardId,
            LocalDate transactionDate,
            LocalDate competenceDate,
            LocalDate cashDate,
            BigDecimal amount,
            String description,
            String fitId,
            TransactionType suggestedType,
            UUID suggestedCategoryId,
            String suggestedCategoryName,
            UUID matchedRuleId,
            Integer installmentNumber,
            Integer installmentTotal,
            boolean duplicate,
            String duplicateReason,
            UUID matchedCounterpartStagingId,
            StagingAction action
    ) {}

    public record ImportFileView(
            UUID id,
            String originalFilename,
            ImportFormat fileFormat,
            String sha256Hash,
            String bankHint,
            UUID targetAccountId,
            UUID targetCardId,
            BigDecimal statementTotal,
            BigDecimal calculatedTotal,
            BigDecimal divergence,
            boolean hasDivergence,
            String referenceMonth,
            boolean encryptedPdf,
            boolean alreadyImported,
            String warnings
    ) {}

    public record BatchDetailView(
            UUID id,
            BatchStatus status,
            int totalRows,
            int newRows,
            int duplicateRows,
            int uncategorizedRows,
            String summary,
            Instant createdAt,
            Instant confirmedAt,
            Instant revertedAt,
            List<ImportFileView> files,
            List<StagingRowView> rows
    ) {}

    public record BatchSummaryView(
            UUID id,
            BatchStatus status,
            int totalRows,
            int newRows,
            int duplicateRows,
            String summary,
            Instant createdAt,
            Instant confirmedAt,
            Instant revertedAt,
            List<String> filenames
    ) {}

    /**
     * Stage 1 & 2 & 3: Upload files, process strictly IN MEMORY, compute SHA-256,
     * parse via Strategy Pattern, deduplicate, auto-categorize, match transfers/bill payments,
     * and persist ONLY in staging (nothing touches the ledger yet!).
     */
    @Transactional
    public BatchDetailView createStagingBatch(List<MultipartFile> files, List<UploadFileMeta> metas) {
        if (files == null || files.isEmpty()) {
            throw ApiException.badRequest("Envie ao menos um arquivo (OFX, CSV ou PDF).");
        }

        Instant now = Instant.now();
        ImportBatch batch = batchRepository.save(new ImportBatch(UUID.randomUUID(), now));

        List<UUID> confirmedBatchIds = batchRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(b -> b.getStatus() == BatchStatus.CONFIRMED)
                .map(ImportBatch::getId)
                .toList();

        List<CategorizationRule> activeRules = ruleService.listActiveRules();
        List<ParsedTransaction> allStaging = new ArrayList<>();
        Set<String> seenHashesInBatch = new HashSet<>();
        Set<String> seenFitIdsInBatch = new HashSet<>();

        for (int i = 0; i < files.size(); i++) {
            MultipartFile file = files.get(i);
            UploadFileMeta meta = (metas != null && i < metas.size()) ? metas.get(i) : new UploadFileMeta(null, null, null, null);

            byte[] content = readBytes(file);
            String filename = file.getOriginalFilename() == null ? "arquivo-" + (i + 1) : file.getOriginalFilename();
            String sha256 = TextNormalizer.sha256Hex(content);
            boolean alreadyImported = !confirmedBatchIds.isEmpty()
                    && fileRepository.existsBySha256HashAndBatchIdIn(sha256, confirmedBatchIds);

            CreditCard card = null;
            UUID accountId = meta.targetAccountId();
            if (meta.targetCardId() != null) {
                card = cardRepository.findById(meta.targetCardId())
                        .orElseThrow(() -> ApiException.notFound("Cartão selecionado não encontrado."));
                accountId = card.getAccountId();
            } else if (accountId != null) {
                card = cardRepository.findByAccountId(accountId).orElse(null);
            }

            if (accountId == null) {
                throw ApiException.badRequest("Selecione a conta ou cartão de destino para o arquivo: " + filename);
            }

            ImportFormat format = detectFormat(filename, content);
            StatementParser.ImportContext ctx = new StatementParser.ImportContext(
                    filename,
                    format,
                    meta.bankHint(),
                    meta.pdfPassword(),
                    accountId,
                    card == null ? null : card.getId(),
                    card != null
            );

            StatementParser parser = parserRegistry.resolve(ctx, content);
            StatementParser.StatementParseResult result = parser.parse(content, ctx);

            List<String> warningList = new ArrayList<>(result.warnings());
            if (alreadyImported) {
                warningList.add("Atenção: este mesmo arquivo (mesmo SHA-256) já foi importado anteriormente.");
            }

            ImportFile importFile = fileRepository.save(new ImportFile(
                    UUID.randomUUID(),
                    batch.getId(),
                    TextNormalizer.truncate(filename, 255),
                    format,
                    sha256,
                    result.detectedBank(),
                    accountId,
                    card == null ? null : card.getId(),
                    result.statementTotal(),
                    result.referenceMonth(),
                    result.encryptedPdf(),
                    alreadyImported,
                    warningList.isEmpty() ? null : String.join(" | ", warningList),
                    now
            ));

            // Clear password reference promptly; raw file bytes are never stored anywhere
            for (StatementParser.ParsedRow row : result.rows()) {
                String normDesc = TextNormalizer.normalizeDescription(row.description());
                String dedupHash = buildDedupHash(accountId, row.date(), row.amount(), normDesc);

                boolean isDuplicate = false;
                String dupReason = null;

                if (row.fitId() != null && !row.fitId().isBlank()) {
                    if (ledgerRepository.existsByExternalFitIdAndStatus(row.fitId(), TransactionStatus.CONFIRMED)) {
                        isDuplicate = true;
                        dupReason = "FITID já importado";
                    } else if (!seenFitIdsInBatch.add(accountId + ":" + row.fitId())) {
                        isDuplicate = true;
                        dupReason = "FITID repetido no lote";
                    }
                }
                if (!isDuplicate) {
                    if (ledgerRepository.existsByDedupHashAndStatus(dedupHash, TransactionStatus.CONFIRMED)) {
                        isDuplicate = true;
                        dupReason = "Lançamento já existe (data, valor e descrição)";
                    } else if (!seenHashesInBatch.add(dedupHash)) {
                        isDuplicate = true;
                        dupReason = "Lançamento repetido no lote";
                    }
                }

                // Determine competence & cash dates
                LocalDate compDate = row.date();
                LocalDate cashDate = row.date();
                if (card != null) {
                    YearMonth invMonth = (result.referenceMonth() != null && !result.referenceMonth().isBlank())
                            ? YearMonth.parse(result.referenceMonth())
                            : cardService.getOrCreateInvoiceForDate(card, row.date()).getClosingDate() != null
                                ? YearMonth.from(cardService.getOrCreateInvoiceForDate(card, row.date()).getDueDate())
                                : YearMonth.from(row.date());
                    CardInvoice inv = cardService.getOrCreateInvoiceForMonth(card, invMonth);
                    compDate = invMonth.atDay(1);
                    cashDate = inv.getDueDate();
                }

                // Suggest transaction type
                TransactionType suggestedType = suggestType(row, card != null, normDesc);

                // Auto-categorize using saved rules (skip rule matching for bill payments / transfers)
                UUID catId = null;
                UUID ruleId = null;
                if (suggestedType == TransactionType.EXPENSE || suggestedType == TransactionType.INCOME) {
                    Optional<CategorizationRule> matched = ruleService.match(row.description(), activeRules);
                    if (matched.isPresent()) {
                        catId = matched.get().getCategoryId();
                        ruleId = matched.get().getId();
                    }
                }

                ParsedTransaction staging = ParsedTransaction.create(
                        batch.getId(),
                        importFile.getId(),
                        accountId,
                        card == null ? null : card.getId(),
                        row.date(),
                        compDate,
                        cashDate,
                        MoneyUtils.scale(row.amount()),
                        row.description(),
                        normDesc,
                        row.fitId(),
                        dedupHash,
                        suggestedType,
                        catId,
                        ruleId,
                        row.installmentNumber(),
                        row.installmentTotal(),
                        isDuplicate,
                        dupReason
                );
                allStaging.add(staging);
            }
        }

        // Cross-file matching: detect checking outflow + card inflow (or transfer between own accounts)
        matchCounterparts(allStaging);

        parsedRepository.saveAll(allStaging);

        int totalRows = allStaging.size();
        int dupRows = (int) allStaging.stream().filter(ParsedTransaction::isDuplicate).count();
        int newRows = totalRows - dupRows;
        String summary = String.format("%d arquivo(s) • %d novo(s) • %d duplicado(s)", files.size(), newRows, dupRows);
        batch.updateStats(totalRows, newRows, dupRows, summary);
        batchRepository.save(batch);

        return getBatchDetail(batch.getId());
    }

    private void matchCounterparts(List<ParsedTransaction> rows) {
        for (int i = 0; i < rows.size(); i++) {
            ParsedTransaction a = rows.get(i);
            if (a.getMatchedCounterpartStagingId() != null || a.isDuplicate()) continue;
            for (int j = i + 1; j < rows.size(); j++) {
                ParsedTransaction b = rows.get(j);
                if (b.getMatchedCounterpartStagingId() != null || b.isDuplicate()) continue;
                if (a.getAccountId().equals(b.getAccountId())) continue;

                boolean oppositeSign = a.getAmount().signum() * b.getAmount().signum() < 0;
                boolean sameAbs = a.getAmount().abs().compareTo(b.getAmount().abs()) == 0;
                long daysApart = Math.abs(ChronoUnit.DAYS.between(a.getTransactionDate(), b.getTransactionDate()));

                if (oppositeSign && sameAbs && daysApart <= 3) {
                    boolean involvesCard = a.getCardId() != null || b.getCardId() != null;
                    TransactionType matchedType = involvesCard ? TransactionType.CARD_PAYMENT : TransactionType.TRANSFER;
                    a.setMatchedCounterpart(b.getId(), matchedType);
                    b.setMatchedCounterpart(a.getId(), matchedType);
                    break;
                }
            }
        }
    }

    private TransactionType suggestType(StatementParser.ParsedRow row, boolean isCard, String normDesc) {
        if (row.amount().compareTo(MoneyUtils.ZERO) < 0) {
            if (!isCard && (normDesc.contains("PAGAMENTO FATURA") || normDesc.contains("PAGTO FATURA")
                    || normDesc.contains("PAGAMENTO DE FATURA") || normDesc.contains("DEBITO AUTOMATICO FATURA"))) {
                return TransactionType.CARD_PAYMENT;
            }
            return TransactionType.EXPENSE;
        } else {
            if (isCard && (normDesc.contains("PAGAMENTO RECEBIDO") || normDesc.contains("PAGAMENTO DE FATURA"))) {
                return TransactionType.CARD_PAYMENT;
            }
            return TransactionType.INCOME;
        }
    }

    @Transactional
    public StagingRowView updateStagingRow(
            UUID batchId,
            UUID rowId,
            UUID categoryId,
            TransactionType type,
            StagingAction action,
            LocalDate competenceDate,
            LocalDate cashDate,
            boolean createRule,
            String rulePattern,
            RuleMatchType ruleMatchType
    ) {
        ImportBatch batch = batchRepository.findById(batchId)
                .orElseThrow(() -> ApiException.notFound("Lote não encontrado."));
        if (batch.getStatus() != BatchStatus.STAGING) {
            throw ApiException.conflict("Apenas lotes em prévia podem ser editados.");
        }
        ParsedTransaction row = parsedRepository.findById(rowId)
                .filter(r -> r.getBatchId().equals(batchId))
                .orElseThrow(() -> ApiException.notFound("Linha da prévia não encontrada."));

        row.updateReview(categoryId, type, action, competenceDate, cashDate);
        parsedRepository.save(row);

        // Optionally create a categorization rule and apply it to other uncategorized rows in the same batch!
        if (createRule && categoryId != null) {
            String pattern = (rulePattern == null || rulePattern.isBlank()) ? row.getDescription() : rulePattern.trim();
            RuleMatchType matchType = ruleMatchType == null ? RuleMatchType.CONTAINS : ruleMatchType;
            CategorizationRule rule = ruleService.createRule(
                    TextNormalizer.truncate("Regra: " + pattern, 120),
                    matchType,
                    pattern,
                    categoryId,
                    50
            );
            List<ParsedTransaction> siblings = parsedRepository.findByBatchIdOrderByTransactionDateAscCreatedAtAsc(batchId);
            List<CategorizationRule> single = List.of(rule);
            for (ParsedTransaction s : siblings) {
                if (s.getSuggestedCategoryId() == null && !s.getId().equals(row.getId())
                        && ruleService.match(s.getDescription(), single).isPresent()) {
                    s.setCategory(categoryId);
                    parsedRepository.save(s);
                }
            }
        }

        Map<UUID, Category> categories = loadCategories();
        Map<UUID, String> filenames = loadFilenames(batchId);
        return toStagingView(row, categories, filenames);
    }

    @Transactional
    public ImportFileView updateFileStatementTotal(UUID batchId, UUID fileId, BigDecimal statementTotal) {
        ImportBatch batch = batchRepository.findById(batchId)
                .orElseThrow(() -> ApiException.notFound("Lote não encontrado."));
        if (batch.getStatus() != BatchStatus.STAGING) {
            throw ApiException.conflict("Apenas lotes em prévia podem ser alterados.");
        }
        ImportFile file = fileRepository.findById(fileId)
                .filter(f -> f.getBatchId().equals(batchId))
                .orElseThrow(() -> ApiException.notFound("Arquivo não encontrado no lote."));
        file.updateStatementTotal(statementTotal == null ? null : MoneyUtils.scale(statementTotal));
        fileRepository.save(file);

        List<ParsedTransaction> rows = parsedRepository.findByBatchIdOrderByTransactionDateAscCreatedAtAsc(batchId);
        return toFileView(file, rows);
    }

    /**
     * Stage 4: Atomically persist all selected staging rows into the immutable ledger
     * and recalculate affected credit card invoices.
     */
    @Transactional
    public BatchDetailView confirmBatch(UUID batchId) {
        ImportBatch batch = batchRepository.findById(batchId)
                .orElseThrow(() -> ApiException.notFound("Lote não encontrado."));
        if (batch.getStatus() != BatchStatus.STAGING) {
            throw ApiException.conflict("Este lote já foi processado (status: " + batch.getStatus() + ").");
        }

        List<ParsedTransaction> rows = parsedRepository.findByBatchIdOrderByTransactionDateAscCreatedAtAsc(batchId);
        List<ImportFile> files = fileRepository.findByBatchIdOrderByCreatedAtAsc(batchId);
        Map<UUID, ImportFile> fileById = new HashMap<>();
        files.forEach(f -> fileById.put(f.getId(), f));

        Set<UUID> touchedInvoices = new HashSet<>();
        int importedCount = 0;

        for (ParsedTransaction row : rows) {
            if (row.getAction() != StagingAction.IMPORT) continue;
            // Skip the credit card side of a matched bill payment to prevent double entry
            if (row.getMatchedCounterpartStagingId() != null && row.getCardId() != null
                    && row.getSuggestedType() == TransactionType.CARD_PAYMENT) {
                continue;
            }

            BigDecimal absAmount = MoneyUtils.scale(row.getAmount().abs());
            if (absAmount.compareTo(MoneyUtils.ZERO) <= 0) continue;

            UUID sourceId;
            UUID destId;
            UUID invoiceId = null;

            if (row.getMatchedCounterpartStagingId() != null
                    && (row.getSuggestedType() == TransactionType.CARD_PAYMENT
                    || row.getSuggestedType() == TransactionType.TRANSFER)) {
                ParsedTransaction counterpart = rows.stream()
                        .filter(r -> r.getId().equals(row.getMatchedCounterpartStagingId()))
                        .findFirst().orElse(null);
                if (counterpart != null && row.getAmount().compareTo(MoneyUtils.ZERO) < 0) {
                    sourceId = row.getAccountId();
                    destId = counterpart.getAccountId();
                } else if (counterpart != null) {
                    // Counterpart (negative side) handles creating the single paired transfer
                    continue;
                } else {
                    sourceId = row.getAccountId();
                    destId = Account.SYSTEM_EXPENSE_ID;
                }
            } else if (row.getSuggestedType() == TransactionType.INCOME) {
                sourceId = Account.SYSTEM_INCOME_ID;
                destId = row.getAccountId();
            } else {
                sourceId = row.getAccountId();
                destId = Account.SYSTEM_EXPENSE_ID;
            }

            if (row.getCardId() != null && (row.getSuggestedType() == TransactionType.EXPENSE
                    || row.getSuggestedType() == TransactionType.INCOME)) {
                CreditCard card = cardRepository.findById(row.getCardId()).orElse(null);
                if (card != null) {
                    YearMonth invMonth = YearMonth.from(row.getCompetenceDate());
                    CardInvoice inv = cardService.getOrCreateInvoiceForMonth(card, invMonth);
                    invoiceId = inv.getId();
                    touchedInvoices.add(invoiceId);
                }
            }

            LedgerTransaction tx = LedgerTransaction.create(
                    sourceId,
                    destId,
                    row.getSuggestedCategoryId(),
                    row.getDescription(),
                    row.getNormalizedDescription(),
                    absAmount,
                    row.getCompetenceDate(),
                    row.getCashDate(),
                    row.getSuggestedType(),
                    null,
                    batch.getId(),
                    invoiceId,
                    null,
                    row.getInstallmentNumber(),
                    row.getInstallmentTotal(),
                    row.getFitId(),
                    row.getDedupHash(),
                    null
            );
            ledgerRepository.save(tx);
            importedCount++;
        }

        // Recalculate affected card invoices and apply official consolidated totals from files
        for (UUID invId : touchedInvoices) {
            cardService.recalculateInvoice(invId);
        }
        for (ImportFile file : files) {
            if (file.getTargetCardId() != null && file.getStatementTotal() != null && file.getReferenceMonth() != null) {
                CreditCard card = cardRepository.findById(file.getTargetCardId()).orElse(null);
                if (card != null) {
                    CardInvoice inv = cardService.getOrCreateInvoiceForMonth(card, YearMonth.parse(file.getReferenceMonth()));
                    cardService.updateConsolidatedTotal(inv.getId(), file.getStatementTotal(), null,
                            "Valor oficial informado na importação: " + file.getOriginalFilename());
                }
            }
        }

        batch.markConfirmed(Instant.now());
        batch.updateStats(batch.getTotalRows(), importedCount, batch.getDuplicateRows(),
                files.size() + " arquivo(s) • " + importedCount + " lançamento(s) confirmado(s)");
        batchRepository.save(batch);

        return getBatchDetail(batch.getId());
    }

    /**
     * Atomically reverses every confirmed ledger transaction belonging to this ImportBatch,
     * preserving complete audit history via immutable REVERSAL entries.
     */
    @Transactional
    public BatchDetailView revertBatch(UUID batchId) {
        ImportBatch batch = batchRepository.findById(batchId)
                .orElseThrow(() -> ApiException.notFound("Lote não encontrado."));
        if (batch.getStatus() != BatchStatus.CONFIRMED) {
            throw ApiException.conflict("Apenas lotes confirmados podem ser revertidos.");
        }

        List<LedgerTransaction> txs = ledgerRepository.findByImportBatchIdAndStatus(
                batchId, TransactionStatus.CONFIRMED
        );
        Set<UUID> touchedInvoices = new HashSet<>();

        for (LedgerTransaction tx : txs) {
            if (tx.getTransactionType() == TransactionType.REVERSAL) continue;
            tx.markReversed();
            ledgerRepository.save(tx);

            LedgerTransaction reversal = LedgerTransaction.create(
                    tx.getDestinationAccountId(),
                    tx.getSourceAccountId(),
                    tx.getCategoryId(),
                    TextNormalizer.truncate("Estorno (lote revertido): " + tx.getDescription(), 255),
                    TextNormalizer.normalizeDescription("ESTORNO " + tx.getDescription()),
                    tx.getAmount(),
                    tx.getCompetenceDate(),
                    tx.getCashDate(),
                    TransactionType.REVERSAL,
                    tx.getId(),
                    batch.getId(),
                    tx.getCardInvoiceId(),
                    tx.getInstallmentGroupId(),
                    tx.getInstallmentNumber(),
                    tx.getInstallmentTotal(),
                    null,
                    null,
                    "Reversão completa do lote de importação."
            );
            ledgerRepository.save(reversal);
            if (tx.getCardInvoiceId() != null) {
                touchedInvoices.add(tx.getCardInvoiceId());
            }
        }

        touchedInvoices.forEach(cardService::recalculateInvoice);
        batch.markReverted(Instant.now());
        batchRepository.save(batch);
        return getBatchDetail(batch.getId());
    }

    @Transactional(readOnly = true)
    public List<BatchSummaryView> listBatches() {
        return batchRepository.findAllByOrderByCreatedAtDesc().stream().map(b -> {
            List<String> filenames = fileRepository.findByBatchIdOrderByCreatedAtAsc(b.getId()).stream()
                    .map(ImportFile::getOriginalFilename)
                    .toList();
            return new BatchSummaryView(
                    b.getId(), b.getStatus(), b.getTotalRows(), b.getNewRows(), b.getDuplicateRows(),
                    b.getSummary(), b.getCreatedAt(), b.getConfirmedAt(), b.getRevertedAt(), filenames
            );
        }).toList();
    }

    @Transactional(readOnly = true)
    public BatchDetailView getBatchDetail(UUID batchId) {
        ImportBatch batch = batchRepository.findById(batchId)
                .orElseThrow(() -> ApiException.notFound("Lote não encontrado."));
        List<ImportFile> files = fileRepository.findByBatchIdOrderByCreatedAtAsc(batchId);
        List<ParsedTransaction> rows = parsedRepository.findByBatchIdOrderByTransactionDateAscCreatedAtAsc(batchId);
        Map<UUID, Category> categories = loadCategories();
        Map<UUID, String> filenames = new HashMap<>();
        files.forEach(f -> filenames.put(f.getId(), f.getOriginalFilename()));

        List<ImportFileView> fileViews = files.stream().map(f -> toFileView(f, rows)).toList();
        List<StagingRowView> rowViews = rows.stream().map(r -> toStagingView(r, categories, filenames)).toList();
        int uncategorized = (int) rows.stream()
                .filter(r -> r.getAction() == StagingAction.IMPORT
                        && (r.getSuggestedType() == TransactionType.EXPENSE || r.getSuggestedType() == TransactionType.INCOME)
                        && r.getSuggestedCategoryId() == null)
                .count();

        return new BatchDetailView(
                batch.getId(), batch.getStatus(), batch.getTotalRows(), batch.getNewRows(),
                batch.getDuplicateRows(), uncategorized, batch.getSummary(),
                batch.getCreatedAt(), batch.getConfirmedAt(), batch.getRevertedAt(),
                fileViews, rowViews
        );
    }

    private ImportFileView toFileView(ImportFile f, List<ParsedTransaction> allRows) {
        BigDecimal calc = MoneyUtils.ZERO;
        for (ParsedTransaction r : allRows) {
            if (!r.getImportFileId().equals(f.getId()) || r.getAction() != StagingAction.IMPORT) continue;
            if (f.getTargetCardId() != null) {
                if (r.getSuggestedType() == TransactionType.EXPENSE) calc = calc.add(r.getAmount().abs());
                else if (r.getSuggestedType() == TransactionType.INCOME) calc = calc.subtract(r.getAmount().abs());
            } else {
                calc = calc.add(r.getAmount());
            }
        }
        calc = MoneyUtils.scale(calc);
        BigDecimal div = f.getStatementTotal() == null
                ? MoneyUtils.ZERO
                : MoneyUtils.scale(f.getStatementTotal().subtract(calc));
        boolean hasDiv = f.getStatementTotal() != null && div.compareTo(MoneyUtils.ZERO) != 0;

        return new ImportFileView(
                f.getId(), f.getOriginalFilename(), f.getFileFormat(), f.getSha256Hash(),
                f.getBankHint(), f.getTargetAccountId(), f.getTargetCardId(),
                f.getStatementTotal(), calc, div, hasDiv,
                f.getReferenceMonth(), f.isEncryptedPdf(), f.isAlreadyImported(), f.getWarnings()
        );
    }

    private StagingRowView toStagingView(ParsedTransaction r, Map<UUID, Category> categories,
                                         Map<UUID, String> filenames) {
        Category cat = r.getSuggestedCategoryId() == null ? null : categories.get(r.getSuggestedCategoryId());
        return new StagingRowView(
                r.getId(), r.getImportFileId(), filenames.getOrDefault(r.getImportFileId(), "—"),
                r.getAccountId(), r.getCardId(),
                r.getTransactionDate(), r.getCompetenceDate(), r.getCashDate(),
                r.getAmount(), r.getDescription(), r.getFitId(),
                r.getSuggestedType(), r.getSuggestedCategoryId(), cat == null ? null : cat.getName(),
                r.getMatchedRuleId(), r.getInstallmentNumber(), r.getInstallmentTotal(),
                r.isDuplicate(), r.getDuplicateReason(), r.getMatchedCounterpartStagingId(),
                r.getAction()
        );
    }

    private String buildDedupHash(UUID accountId, LocalDate date, BigDecimal amount, String normDesc) {
        String key = accountId + "|" + date + "|" + MoneyUtils.scale(amount).toPlainString() + "|" + normDesc;
        return TextNormalizer.sha256Hex(key);
    }

    private ImportFormat detectFormat(String filename, byte[] content) {
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".ofx") || lower.endsWith(".qfx")) return ImportFormat.OFX;
        if (lower.endsWith(".pdf")) return ImportFormat.PDF;
        if (lower.endsWith(".csv") || lower.endsWith(".txt")) return ImportFormat.CSV;
        if (content.length >= 4 && content[0] == '%' && content[1] == 'P' && content[2] == 'D' && content[3] == 'F') {
            return ImportFormat.PDF;
        }
        String probe = new String(content, 0, Math.min(content.length, 300)).toUpperCase(Locale.ROOT);
        if (probe.contains("OFXHEADER") || probe.contains("<OFX>")) return ImportFormat.OFX;
        return ImportFormat.CSV;
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw ApiException.badRequest("Não foi possível ler o arquivo enviado.");
        }
    }

    private Map<UUID, Category> loadCategories() {
        Map<UUID, Category> map = new HashMap<>();
        categoryRepository.findAll().forEach(c -> map.put(c.getId(), c));
        return map;
    }

    private Map<UUID, String> loadFilenames(UUID batchId) {
        Map<UUID, String> map = new HashMap<>();
        fileRepository.findByBatchIdOrderByCreatedAtAsc(batchId)
                .forEach(f -> map.put(f.getId(), f.getOriginalFilename()));
        return map;
    }
}
