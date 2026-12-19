package com.personalfinance.imports;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/rules")
public class RuleController {

    private final CategorizationRuleService ruleService;

    public RuleController(CategorizationRuleService ruleService) {
        this.ruleService = ruleService;
    }

    public record CreateRuleRequest(
            @NotBlank(message = "Informe o nome da regra.") String name,
            @NotNull(message = "Informe o tipo (CONTAINS ou REGEX).") RuleMatchType matchType,
            @NotBlank(message = "Informe o padrão de busca.") String pattern,
            @NotNull(message = "Informe a categoria.") UUID categoryId,
            Integer priority
    ) {}

    public record UpdateRuleRequest(
            String name,
            RuleMatchType matchType,
            String pattern,
            UUID categoryId,
            Integer priority,
            Boolean active
    ) {}

    @GetMapping
    public List<CategorizationRule> listRules() {
        return ruleService.listRules();
    }

    @PostMapping
    public CategorizationRule createRule(@Valid @RequestBody CreateRuleRequest req) {
        return ruleService.createRule(req.name(), req.matchType(), req.pattern(), req.categoryId(), req.priority());
    }

    @PutMapping("/{id}")
    public CategorizationRule updateRule(@PathVariable UUID id, @RequestBody UpdateRuleRequest req) {
        return ruleService.updateRule(id, req.name(), req.matchType(), req.pattern(), req.categoryId(), req.priority(), req.active());
    }

    @DeleteMapping("/{id}")
    public void deleteRule(@PathVariable UUID id) {
        ruleService.deleteRule(id);
    }
}
