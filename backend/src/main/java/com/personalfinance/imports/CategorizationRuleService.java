package com.personalfinance.imports;

import com.personalfinance.common.ApiException;
import com.personalfinance.common.TextNormalizer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

@Service
public class CategorizationRuleService {

    private final CategorizationRuleRepository ruleRepository;

    public CategorizationRuleService(CategorizationRuleRepository ruleRepository) {
        this.ruleRepository = ruleRepository;
    }

    public List<CategorizationRule> listRules() {
        return ruleRepository.findAllByOrderByPriorityAscNameAsc();
    }

    public List<CategorizationRule> listActiveRules() {
        return ruleRepository.findByActiveTrueOrderByPriorityAscNameAsc();
    }

    public Optional<CategorizationRule> match(String description, List<CategorizationRule> activeRules) {
        String normalized = TextNormalizer.normalizeDescription(description);
        String upperRaw = description == null ? "" : description.toUpperCase(Locale.ROOT);

        for (CategorizationRule rule : activeRules) {
            if (!rule.isActive()) continue;
            if (rule.getMatchType() == RuleMatchType.CONTAINS) {
                String target = TextNormalizer.normalizeDescription(rule.getPattern());
                if (!target.isEmpty() && normalized.contains(target)) {
                    return Optional.of(rule);
                }
            } else {
                try {
                    Pattern p = Pattern.compile(rule.getPattern(), Pattern.CASE_INSENSITIVE);
                    if (p.matcher(normalized).find() || p.matcher(upperRaw).find()) {
                        return Optional.of(rule);
                    }
                } catch (PatternSyntaxException ignored) {}
            }
        }
        return Optional.empty();
    }

    @Transactional
    public CategorizationRule createRule(String name, RuleMatchType matchType, String pattern,
                                         UUID categoryId, Integer priority) {
        validatePattern(matchType, pattern);
        CategorizationRule rule = new CategorizationRule(
                UUID.randomUUID(),
                name,
                matchType,
                pattern,
                categoryId,
                priority == null ? 100 : priority,
                Instant.now()
        );
        return ruleRepository.save(rule);
    }

    @Transactional
    public CategorizationRule updateRule(UUID id, String name, RuleMatchType matchType, String pattern,
                                         UUID categoryId, Integer priority, Boolean active) {
        CategorizationRule rule = ruleRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Regra não encontrada."));
        if (pattern != null) {
            validatePattern(matchType == null ? rule.getMatchType() : matchType, pattern);
        }
        rule.update(name, matchType, pattern, categoryId, priority, active);
        return ruleRepository.save(rule);
    }

    @Transactional
    public void deleteRule(UUID id) {
        if (!ruleRepository.existsById(id)) {
            throw ApiException.notFound("Regra não encontrada.");
        }
        ruleRepository.deleteById(id);
    }

    private void validatePattern(RuleMatchType matchType, String pattern) {
        if (pattern == null || pattern.isBlank()) {
            throw ApiException.badRequest("Informe o padrão de correspondência da regra.");
        }
        if (matchType == RuleMatchType.REGEX) {
            try {
                Pattern.compile(pattern, Pattern.CASE_INSENSITIVE);
            } catch (PatternSyntaxException ex) {
                throw ApiException.badRequest("Expressão regular inválida: " + ex.getDescription());
            }
        }
    }
}
