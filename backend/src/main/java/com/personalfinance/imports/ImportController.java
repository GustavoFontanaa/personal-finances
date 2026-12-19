package com.personalfinance.imports;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.personalfinance.common.ApiException;
import com.personalfinance.ledger.TransactionType;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/imports")
public class ImportController {

    private final ImportService importService;
    private final ObjectMapper objectMapper;

    public ImportController(ImportService importService, ObjectMapper objectMapper) {
        this.importService = importService;
        this.objectMapper = objectMapper;
    }

    public record UpdateStagingRowRequest(
            UUID categoryId,
            TransactionType suggestedType,
            StagingAction action,
            LocalDate competenceDate,
            LocalDate cashDate,
            boolean createRule,
            String rulePattern,
            RuleMatchType ruleMatchType
    ) {}

    public record UpdateStatementTotalRequest(BigDecimal statementTotal) {}

    @PostMapping(value = "/batches", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportService.BatchDetailView uploadBatch(
            @RequestPart("files") List<MultipartFile> files,
            @RequestPart(value = "metadata", required = false) String metadataJson
    ) {
        List<ImportService.UploadFileMeta> metas = parseMetas(metadataJson);
        return importService.createStagingBatch(files, metas);
    }

    @GetMapping("/batches")
    public List<ImportService.BatchSummaryView> listBatches() {
        return importService.listBatches();
    }

    @GetMapping("/batches/{batchId}")
    public ImportService.BatchDetailView getBatch(@PathVariable UUID batchId) {
        return importService.getBatchDetail(batchId);
    }

    @PatchMapping("/batches/{batchId}/rows/{rowId}")
    public ImportService.StagingRowView updateRow(
            @PathVariable UUID batchId,
            @PathVariable UUID rowId,
            @RequestBody UpdateStagingRowRequest req
    ) {
        return importService.updateStagingRow(
                batchId, rowId, req.categoryId(), req.suggestedType(), req.action(),
                req.competenceDate(), req.cashDate(), req.createRule(), req.rulePattern(), req.ruleMatchType()
        );
    }

    @PatchMapping("/batches/{batchId}/files/{fileId}")
    public ImportService.ImportFileView updateFileTotal(
            @PathVariable UUID batchId,
            @PathVariable UUID fileId,
            @RequestBody UpdateStatementTotalRequest req
    ) {
        return importService.updateFileStatementTotal(batchId, fileId, req.statementTotal());
    }

    @PostMapping("/batches/{batchId}/confirm")
    public ImportService.BatchDetailView confirmBatch(@PathVariable UUID batchId) {
        return importService.confirmBatch(batchId);
    }

    @PostMapping("/batches/{batchId}/revert")
    public ImportService.BatchDetailView revertBatch(@PathVariable UUID batchId) {
        return importService.revertBatch(batchId);
    }

    private List<ImportService.UploadFileMeta> parseMetas(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            throw ApiException.badRequest("Metadados de importação inválidos.");
        }
    }
}
