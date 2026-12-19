package com.personalfinance.ledger;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final LedgerService ledgerService;

    public TransactionController(LedgerService ledgerService) {
        this.ledgerService = ledgerService;
    }

    public record CreateTransactionRequest(
            @NotNull(message = "Informe o tipo de lançamento.") TransactionType transactionType,
            UUID sourceAccountId,
            UUID destinationAccountId,
            UUID categoryId,
            @NotBlank(message = "Informe a descrição.") String description,
            @NotNull(message = "Informe o valor.") BigDecimal amount,
            LocalDate competenceDate,
            LocalDate cashDate,
            Integer installmentCount,
            String notes
    ) {}

    public record ReverseRequest(String reason) {}

    @GetMapping
    public List<LedgerService.TransactionView> listTransactions(
            @RequestParam(required = false) String month,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) TransactionType type
    ) {
        return ledgerService.listByMonth(month, accountId, categoryId, type);
    }

    @PostMapping
    public List<LedgerService.TransactionView> createTransaction(@Valid @RequestBody CreateTransactionRequest req) {
        return ledgerService.createManualTransaction(
                req.transactionType(),
                req.sourceAccountId(),
                req.destinationAccountId(),
                req.categoryId(),
                req.description(),
                req.amount(),
                req.competenceDate(),
                req.cashDate(),
                req.installmentCount(),
                req.notes()
        );
    }

    @PostMapping("/{id}/reverse")
    public LedgerService.TransactionView reverseTransaction(
            @PathVariable UUID id,
            @RequestBody(required = false) ReverseRequest req
    ) {
        return ledgerService.reverseTransaction(id, req == null ? null : req.reason());
    }
}
