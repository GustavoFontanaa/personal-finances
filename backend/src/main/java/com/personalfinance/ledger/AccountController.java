package com.personalfinance.ledger;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final LedgerService ledgerService;

    public AccountController(LedgerService ledgerService) {
        this.ledgerService = ledgerService;
    }

    public record CreateAccountRequest(
            @NotBlank(message = "Informe o nome da conta.") String name,
            @NotNull(message = "Informe o tipo da conta.") AccountType accountType,
            Institution institution,
            BigDecimal initialBalance,
            String color
    ) {}

    public record UpdateAccountRequest(
            String name,
            Institution institution,
            BigDecimal initialBalance,
            String color,
            Boolean active
    ) {}

    @GetMapping
    public List<LedgerService.AccountView> listAccounts() {
        return ledgerService.listAccounts();
    }

    @PostMapping
    public LedgerService.AccountView createAccount(@Valid @RequestBody CreateAccountRequest req) {
        return ledgerService.createAccount(
                req.name(), req.accountType(), req.institution(), req.initialBalance(), req.color()
        );
    }

    @PutMapping("/{id}")
    public LedgerService.AccountView updateAccount(@PathVariable UUID id, @Valid @RequestBody UpdateAccountRequest req) {
        return ledgerService.updateAccount(id, req.name(), req.institution(), req.initialBalance(), req.color(), req.active());
    }
}
