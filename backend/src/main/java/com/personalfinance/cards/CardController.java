package com.personalfinance.cards;

import com.personalfinance.ledger.Institution;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/cards")
public class CardController {

    private final CardService cardService;

    public CardController(CardService cardService) {
        this.cardService = cardService;
    }

    public record CreateCardRequest(
            @NotBlank(message = "Informe o nome do cartão.") String name,
            Institution issuer,
            String lastFour,
            @Min(1) @Max(31) int closingDay,
            @Min(1) @Max(31) int dueDay,
            @NotNull BigDecimal creditLimit,
            String color
    ) {}

    public record UpdateCardRequest(
            String name,
            Institution issuer,
            String lastFour,
            @Min(1) @Max(31) Integer closingDay,
            @Min(1) @Max(31) Integer dueDay,
            BigDecimal creditLimit,
            String color,
            Boolean active
    ) {}

    public record ConsolidateInvoiceRequest(
            BigDecimal consolidatedTotal,
            InvoiceStatus status,
            String notes
    ) {}

    @GetMapping
    public List<CardService.CardView> listCards() {
        return cardService.listCards();
    }

    @PostMapping
    public CreditCard createCard(@Valid @RequestBody CreateCardRequest req) {
        return cardService.createCard(
                req.name(), req.issuer(), req.lastFour(),
                req.closingDay(), req.dueDay(), req.creditLimit(), req.color()
        );
    }

    @PutMapping("/{cardId}")
    public CreditCard updateCard(@PathVariable UUID cardId, @Valid @RequestBody UpdateCardRequest req) {
        return cardService.updateCard(
                cardId, req.name(), req.issuer(), req.lastFour(),
                req.closingDay(), req.dueDay(), req.creditLimit(), req.color(), req.active()
        );
    }

    @GetMapping("/{cardId}/invoices")
    public List<CardService.InvoiceView> listInvoices(@PathVariable UUID cardId) {
        return cardService.listInvoices(cardId);
    }

    @PatchMapping("/invoices/{invoiceId}")
    public CardService.InvoiceView consolidateInvoice(
            @PathVariable UUID invoiceId,
            @RequestBody ConsolidateInvoiceRequest req
    ) {
        return cardService.updateConsolidatedTotal(invoiceId, req.consolidatedTotal(), req.status(), req.notes());
    }
}
