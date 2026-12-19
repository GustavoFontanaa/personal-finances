package com.personalfinance.ledger;

import com.personalfinance.common.ApiException;
import com.personalfinance.common.MoneyUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    private final CategoryRepository categoryRepository;

    public CategoryController(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    public record CreateCategoryRequest(
            @NotBlank(message = "Informe o nome da categoria.") String name,
            @NotNull(message = "Informe o tipo (INCOME ou EXPENSE).") CategoryKind kind,
            String color,
            String icon,
            BigDecimal monthlyBudget
    ) {}

    public record UpdateCategoryRequest(
            String name,
            String color,
            String icon,
            BigDecimal monthlyBudget,
            Boolean active
    ) {}

    @GetMapping
    public List<Category> listCategories() {
        return categoryRepository.findAllByOrderByKindAscNameAsc();
    }

    @PostMapping
    public Category createCategory(@Valid @RequestBody CreateCategoryRequest req) {
        Category cat = new Category(
                UUID.randomUUID(),
                req.name(),
                req.kind(),
                req.color(),
                req.icon(),
                req.monthlyBudget() == null ? null : MoneyUtils.scale(req.monthlyBudget()),
                Instant.now()
        );
        return categoryRepository.save(cat);
    }

    @PutMapping("/{id}")
    public Category updateCategory(@PathVariable UUID id, @RequestBody UpdateCategoryRequest req) {
        Category cat = categoryRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Categoria não encontrada."));
        cat.update(
                req.name(),
                req.color(),
                req.icon(),
                req.monthlyBudget() == null ? null : MoneyUtils.scale(req.monthlyBudget()),
                req.active()
        );
        return categoryRepository.save(cat);
    }
}
