import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { ApiService } from '../../core/api.service';
import { CategorizationRule, Category, CategoryKind, RuleMatchType } from '../../core/models';
import { extractErrorMessage, formatBRL } from '../../core/format';

@Component({
  selector: 'app-categories',
  standalone: true,
  imports: [FormsModule],
  template: `
    <div class="page-header">
      <div>
        <h1>Categorias e Regras</h1>
        <p>Defina limites de orçamento mensal e regras automáticas para classificar importações</p>
      </div>
    </div>

    @if (error()) {
      <div class="alert alert-error" style="margin-bottom: 16px;">{{ error() }}</div>
    }
    @if (success()) {
      <div class="alert alert-success" style="margin-bottom: 16px;">{{ success() }}</div>
    }

    <div class="grid-2">
      <!-- Categorias & Orçamento -->
      <div class="card">
        <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px;">
          <h3 style="font-size: 16px; font-weight: 700;">Categorias e Orçamento</h3>
          <button class="btn btn-primary btn-sm" (click)="showCatForm.set(!showCatForm())">
            {{ showCatForm() ? 'Fechar' : '+ Categoria' }}
          </button>
        </div>

        @if (showCatForm()) {
          <form (ngSubmit)="createCategory()" class="inline-form">
            <input class="input" name="catName" [(ngModel)]="catForm.name" placeholder="Nome" required />
            <select class="select" name="catKind" [(ngModel)]="catForm.kind">
              <option value="EXPENSE">Despesa</option>
              <option value="INCOME">Receita</option>
            </select>
            <input class="input" type="number" step="0.01" name="catBudget" [(ngModel)]="catForm.monthlyBudget" placeholder="Orçamento (opcional)" />
            <button class="btn btn-success btn-sm" type="submit">Salvar</button>
          </form>
        }

        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>Categoria</th>
                <th>Tipo</th>
                <th class="text-right">Orçamento / mês</th>
              </tr>
            </thead>
            <tbody>
              @for (cat of categories(); track cat.id) {
                <tr>
                  <td>
                    <span class="cat-label">
                      <span class="swatch" [style.background]="cat.color"></span>
                      {{ cat.name }}
                    </span>
                  </td>
                  <td>
                    <span class="badge" [class]="cat.kind === 'INCOME' ? 'badge-income' : 'badge-expense'">
                      {{ cat.kind === 'INCOME' ? 'Receita' : 'Despesa' }}
                    </span>
                  </td>
                  <td class="text-right">
                    @if (cat.kind === 'EXPENSE') {
                      <input
                        class="input tabular"
                        type="number"
                        step="10"
                        style="max-width: 120px; text-align: right; display: inline-block; padding: 5px 8px;"
                        [ngModel]="cat.monthlyBudget"
                        (blur)="saveBudget(cat, $any($event.target).value)"
                        placeholder="Sem limite"
                      />
                    } @else {
                      <span class="text-soft">—</span>
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      </div>

      <!-- Regras Automáticas -->
      <div class="card">
        <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px;">
          <h3 style="font-size: 16px; font-weight: 700;">Regras Automáticas</h3>
          <button class="btn btn-primary btn-sm" (click)="showRuleForm.set(!showRuleForm())">
            {{ showRuleForm() ? 'Fechar' : '+ Regra' }}
          </button>
        </div>

        @if (showRuleForm()) {
          <form (ngSubmit)="createRule()" class="rule-form">
            <input class="input" name="rName" [(ngModel)]="ruleForm.name" placeholder="Nome da regra (ex.: iFood)" required />
            <div class="grid-2">
              <select class="select" name="rType" [(ngModel)]="ruleForm.matchType">
                <option value="CONTAINS">Contém texto</option>
                <option value="REGEX">Regex</option>
              </select>
              <select class="select" name="rCat" [(ngModel)]="ruleForm.categoryId" required>
                @for (cat of categories(); track cat.id) {
                  <option [value]="cat.id">{{ cat.name }}</option>
                }
              </select>
            </div>
            <input class="input" name="rPattern" [(ngModel)]="ruleForm.pattern" placeholder="Ex.: IFOOD ou (NETFLIX|SPOTIFY)" required />
            <button class="btn btn-success btn-sm" type="submit" style="align-self: flex-end;">Adicionar Regra</button>
          </form>
        }

        @if (rules().length === 0) {
          <div class="empty-state">Nenhuma regra configurada.</div>
        } @else {
          <div class="table-wrap">
            <table class="data-table">
              <thead>
                <tr>
                  <th>Regra / Padrão</th>
                  <th>Categoria</th>
                  <th class="text-right">Ação</th>
                </tr>
              </thead>
              <tbody>
                @for (rule of rules(); track rule.id) {
                  <tr>
                    <td>
                      <div class="fw-600">{{ rule.name }}</div>
                      <div class="text-soft" style="font-size: 11px; word-break: break-all;">
                        <span class="badge badge-muted">{{ rule.matchType }}</span> {{ rule.pattern }}
                      </div>
                    </td>
                    <td>{{ categoryName(rule.categoryId) }}</td>
                    <td class="text-right">
                      <button class="btn btn-danger btn-sm" (click)="deleteRule(rule)">Excluir</button>
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
      </div>
    </div>
  `,
  styles: [`
    .cat-label { display: inline-flex; align-items: center; gap: 8px; font-weight: 500; }
    .swatch { width: 10px; height: 10px; border-radius: 3px; }
    .inline-form { display: grid; grid-template-columns: 1.5fr 1fr 1fr auto; gap: 8px; margin-bottom: 14px; }
    .rule-form { display: flex; flex-direction: column; gap: 8px; margin-bottom: 14px; padding: 12px; background: var(--bg); border-radius: 10px; }
    @media (max-width: 720px) { .inline-form { grid-template-columns: 1fr; } }
  `]
})
export class CategoriesComponent implements OnInit {
  private readonly api = inject(ApiService);

  readonly categories = signal<Category[]>([]);
  readonly rules = signal<CategorizationRule[]>([]);
  readonly showCatForm = signal(false);
  readonly showRuleForm = signal(false);
  readonly error = signal<string | null>(null);
  readonly success = signal<string | null>(null);

  catForm = { name: '', kind: 'EXPENSE' as CategoryKind, monthlyBudget: null as number | null, color: '#6366F1' };
  ruleForm = { name: '', matchType: 'CONTAINS' as RuleMatchType, pattern: '', categoryId: '' };

  brl = formatBRL;

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    forkJoin({
      categories: this.api.listCategories(),
      rules: this.api.listRules()
    }).subscribe({
      next: ({ categories, rules }) => {
        this.categories.set(categories);
        this.rules.set(rules);
        if (!this.ruleForm.categoryId && categories.length > 0) {
          this.ruleForm.categoryId = categories[0].id;
        }
      },
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  categoryName(id: string): string {
    return this.categories().find(c => c.id === id)?.name ?? '—';
  }

  createCategory(): void {
    this.api.createCategory(this.catForm).subscribe({
      next: () => {
        this.showCatForm.set(false);
        this.catForm = { name: '', kind: 'EXPENSE', monthlyBudget: null, color: '#6366F1' };
        this.success.set('Categoria criada.');
        this.reload();
      },
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  saveBudget(cat: Category, raw: string): void {
    const budget = raw === '' ? null : Number(raw);
    this.api.updateCategory(cat.id, { monthlyBudget: budget }).subscribe({
      next: () => this.success.set(`Orçamento de "${cat.name}" atualizado.`),
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  createRule(): void {
    this.api.createRule(this.ruleForm).subscribe({
      next: () => {
        this.showRuleForm.set(false);
        this.ruleForm.name = '';
        this.ruleForm.pattern = '';
        this.success.set('Regra criada.');
        this.reload();
      },
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  deleteRule(rule: CategorizationRule): void {
    if (!window.confirm(`Excluir a regra "${rule.name}"?`)) return;
    this.api.deleteRule(rule.id).subscribe({
      next: () => this.reload(),
      error: err => this.error.set(extractErrorMessage(err))
    });
  }
}
