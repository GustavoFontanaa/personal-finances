import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { ApiService } from '../../core/api.service';
import { AccountView, Category, TransactionType, TransactionView } from '../../core/models';
import {
  currentMonthKey, extractErrorMessage, formatBRL, formatDateBR,
  formatMonthLabel, shiftMonth, txTypeLabel
} from '../../core/format';

@Component({
  selector: 'app-transactions',
  standalone: true,
  imports: [FormsModule],
  template: `
    <div class="page-header">
      <div>
        <h1>Lançamentos</h1>
        <p>Histórico imutável por competência e data de caixa</p>
      </div>
      <div style="display: flex; align-items: center; gap: 10px; flex-wrap: wrap;">
        <div class="month-picker">
          <button class="btn btn-ghost btn-sm" (click)="changeMonth(-1)">‹</button>
          <span class="month-label">{{ monthLabel() }}</span>
          <button class="btn btn-ghost btn-sm" (click)="changeMonth(1)">›</button>
        </div>
        <button class="btn btn-primary" (click)="openModal()">+ Novo Lançamento</button>
      </div>
    </div>

    @if (error()) {
      <div class="alert alert-error" style="margin-bottom: 16px;">{{ error() }}</div>
    }

    <div class="card" style="margin-bottom: 16px; padding: 14px 16px;">
      <div class="filters">
        <select class="select" [(ngModel)]="filterAccountId" (ngModelChange)="loadTransactions()">
          <option value="">Todas as contas e cartões</option>
          @for (acc of accounts(); track acc.id) {
            <option [value]="acc.id">{{ acc.name }}</option>
          }
        </select>
        <select class="select" [(ngModel)]="filterCategoryId" (ngModelChange)="loadTransactions()">
          <option value="">Todas as categorias</option>
          @for (cat of categories(); track cat.id) {
            <option [value]="cat.id">{{ cat.name }}</option>
          }
        </select>
        <select class="select" [(ngModel)]="filterType" (ngModelChange)="loadTransactions()">
          <option value="">Todos os tipos</option>
          <option value="EXPENSE">Despesa</option>
          <option value="INCOME">Receita</option>
          <option value="TRANSFER">Transferência</option>
          <option value="CARD_PAYMENT">Pagamento de fatura</option>
          <option value="INVESTMENT_CONTRIBUTION">Aporte em investimento</option>
        </select>
      </div>
    </div>

    <div class="card">
      @if (transactions().length === 0) {
        <div class="empty-state">Nenhum lançamento encontrado para este mês e filtros.</div>
      } @else {
        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>Competência / Caixa</th>
                <th>Descrição</th>
                <th>Origem → Destino</th>
                <th>Categoria</th>
                <th class="text-right">Valor</th>
                <th class="text-right">Ação</th>
              </tr>
            </thead>
            <tbody>
              @for (tx of transactions(); track tx.id) {
                <tr [class.reversed]="tx.status === 'REVERSED'">
                  <td class="tabular" style="white-space: nowrap;">
                    <div class="fw-600">{{ dateBR(tx.competenceDate) }}</div>
                    <div class="text-soft" style="font-size: 11px;">Caixa: {{ dateBR(tx.cashDate) }}</div>
                  </td>
                  <td>
                    <div class="fw-600">{{ tx.description }}</div>
                    <div style="display: flex; gap: 6px; margin-top: 2px;">
                      <span class="badge badge-muted">{{ labelType(tx.transactionType) }}</span>
                      @if (tx.installmentTotal) {
                        <span class="badge badge-primary">{{ tx.installmentNumber }}/{{ tx.installmentTotal }}</span>
                      }
                      @if (tx.status === 'REVERSED') {
                        <span class="badge badge-warning">Estornado</span>
                      }
                    </div>
                  </td>
                  <td class="text-muted" style="font-size: 12px;">
                    {{ tx.sourceAccountName }} → {{ tx.destinationAccountName }}
                  </td>
                  <td>
                    @if (tx.categoryName) {
                      <span class="cat-pill">
                        <span class="swatch" [style.background]="tx.categoryColor || '#64748B'"></span>
                        {{ tx.categoryName }}
                      </span>
                    } @else {
                      <span class="text-soft">—</span>
                    }
                  </td>
                  <td class="text-right tabular fw-600"
                      [class.text-income]="tx.transactionType === 'INCOME'"
                      [class.text-expense]="tx.transactionType === 'EXPENSE'">
                    {{ tx.transactionType === 'INCOME' ? '+' : (tx.transactionType === 'EXPENSE' ? '-' : '') }}{{ brl(tx.amount) }}
                  </td>
                  <td class="text-right">
                    @if (tx.status === 'CONFIRMED') {
                      <button class="btn btn-ghost btn-sm" (click)="reverse(tx)">Estornar</button>
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }
    </div>

    @if (showModal()) {
      <div class="modal-backdrop" (click)="showModal.set(false)">
        <div class="modal" (click)="$event.stopPropagation()">
          <div class="modal-header">
            <h2>Novo Lançamento</h2>
            <button class="btn btn-ghost btn-sm" (click)="showModal.set(false)">✕</button>
          </div>

          <form (ngSubmit)="saveTransaction()" style="display: flex; flex-direction: column; gap: 13px;">
            <div class="field">
              <label>Tipo</label>
              <select class="select" name="type" [(ngModel)]="form.transactionType">
                <option value="EXPENSE">Despesa</option>
                <option value="INCOME">Receita</option>
                <option value="TRANSFER">Transferência entre contas</option>
                <option value="CARD_PAYMENT">Pagamento de fatura</option>
                <option value="INVESTMENT_CONTRIBUTION">Aporte em investimento</option>
              </select>
            </div>

            <div class="field">
              <label>Descrição</label>
              <input class="input" name="desc" [(ngModel)]="form.description" placeholder="Ex.: Supermercado, Salário..." required />
            </div>

            <div class="grid-2">
              <div class="field">
                <label>Valor total (R$)</label>
                <input class="input tabular" type="number" step="0.01" min="0.01" name="amount" [(ngModel)]="form.amount" required />
              </div>
              <div class="field">
                <label>Data (competência)</label>
                <input class="input" type="date" name="date" [(ngModel)]="form.competenceDate" required />
              </div>
            </div>

            @if (form.transactionType !== 'INCOME') {
              <div class="field">
                <label>{{ form.transactionType === 'EXPENSE' ? 'Conta ou Cartão de origem' : 'Conta de origem' }}</label>
                <select class="select" name="src" [(ngModel)]="form.sourceAccountId" required>
                  @for (acc of accounts(); track acc.id) {
                    <option [value]="acc.id">{{ acc.name }}</option>
                  }
                </select>
              </div>
            }

            @if (form.transactionType !== 'EXPENSE') {
              <div class="field">
                <label>Conta de destino</label>
                <select class="select" name="dst" [(ngModel)]="form.destinationAccountId" required>
                  @for (acc of accounts(); track acc.id) {
                    <option [value]="acc.id">{{ acc.name }}</option>
                  }
                </select>
              </div>
            }

            @if (form.transactionType === 'EXPENSE' || form.transactionType === 'INCOME') {
              <div class="field">
                <label>Categoria</label>
                <select class="select" name="cat" [(ngModel)]="form.categoryId">
                  <option value="">Sem categoria</option>
                  @for (cat of filteredModalCategories(); track cat.id) {
                    <option [value]="cat.id">{{ cat.name }}</option>
                  }
                </select>
              </div>
            }

            @if (form.transactionType === 'EXPENSE') {
              <div class="field">
                <label>Parcelas (opcional — divide o valor por mês na fatura)</label>
                <input class="input" type="number" min="1" max="60" name="inst" [(ngModel)]="form.installmentCount" />
                @if (form.installmentCount >= 2 && form.amount > 0) {
                  <span class="text-soft" style="font-size: 12px;">
                    Prévia: {{ form.installmentCount }}x de ~{{ brl(form.amount / form.installmentCount) }} por mês.
                  </span>
                }
              </div>
            }

            <div style="display: flex; justify-content: flex-end; gap: 8px; margin-top: 6px;">
              <button type="button" class="btn btn-ghost" (click)="showModal.set(false)">Cancelar</button>
              <button type="submit" class="btn btn-primary">Salvar Lançamento</button>
            </div>
          </form>
        </div>
      </div>
    }
  `,
  styles: [`
    .month-picker {
      display: inline-flex; align-items: center; gap: 6px; background: #fff;
      border: 1px solid var(--border); border-radius: 10px; padding: 4px 6px;
    }
    .month-label { min-width: 132px; text-align: center; font-weight: 600; font-size: 13px; }
    .filters { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px; }
    .reversed td { opacity: 0.5; text-decoration: line-through; }
    .cat-pill { display: inline-flex; align-items: center; gap: 6px; font-size: 12px; font-weight: 500; }
    .swatch { width: 8px; height: 8px; border-radius: 3px; }
    @media (max-width: 720px) { .filters { grid-template-columns: 1fr; } }
  `]
})
export class TransactionsComponent implements OnInit {
  private readonly api = inject(ApiService);

  readonly month = signal(currentMonthKey());
  readonly accounts = signal<AccountView[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly transactions = signal<TransactionView[]>([]);
  readonly showModal = signal(false);
  readonly error = signal<string | null>(null);

  filterAccountId = '';
  filterCategoryId = '';
  filterType = '';

  form = {
    transactionType: 'EXPENSE' as TransactionType,
    sourceAccountId: '',
    destinationAccountId: '',
    categoryId: '',
    description: '',
    amount: 0,
    competenceDate: new Date().toISOString().slice(0, 10),
    installmentCount: 1
  };

  brl = formatBRL;
  dateBR = formatDateBR;
  labelType = txTypeLabel;

  monthLabel(): string { return formatMonthLabel(this.month()); }

  filteredModalCategories(): Category[] {
    const kind = this.form.transactionType === 'INCOME' ? 'INCOME' : 'EXPENSE';
    return this.categories().filter(c => c.kind === kind && c.active);
  }

  ngOnInit(): void {
    forkJoin({
      accounts: this.api.listAccounts(),
      categories: this.api.listCategories()
    }).subscribe(({ accounts, categories }) => {
      this.accounts.set(accounts);
      this.categories.set(categories);
      if (accounts.length > 0) {
        this.form.sourceAccountId = accounts[0].id;
        this.form.destinationAccountId = accounts[0].id;
      }
      this.loadTransactions();
    });
  }

  changeMonth(delta: number): void {
    this.month.set(shiftMonth(this.month(), delta));
    this.loadTransactions();
  }

  loadTransactions(): void {
    this.error.set(null);
    this.api.listTransactions({
      month: this.month(),
      accountId: this.filterAccountId || undefined,
      categoryId: this.filterCategoryId || undefined,
      type: (this.filterType as TransactionType) || undefined
    }).subscribe({
      next: txs => this.transactions.set(txs),
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  openModal(): void {
    this.form.description = '';
    this.form.amount = 0;
    this.form.installmentCount = 1;
    this.form.categoryId = '';
    this.form.competenceDate = new Date().toISOString().slice(0, 10);
    this.showModal.set(true);
  }

  saveTransaction(): void {
    this.error.set(null);
    this.api.createTransaction({
      transactionType: this.form.transactionType,
      sourceAccountId: this.form.transactionType === 'INCOME' ? null : this.form.sourceAccountId,
      destinationAccountId: this.form.transactionType === 'EXPENSE' ? null : this.form.destinationAccountId,
      categoryId: this.form.categoryId || null,
      description: this.form.description,
      amount: Number(this.form.amount),
      competenceDate: this.form.competenceDate,
      installmentCount: this.form.installmentCount >= 2 ? this.form.installmentCount : null
    }).subscribe({
      next: () => {
        this.showModal.set(false);
        this.loadTransactions();
      },
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  reverse(tx: TransactionView): void {
    if (!window.confirm(`Estornar "${tx.description}"? O lançamento original será mantido no histórico como estornado.`)) {
      return;
    }
    this.api.reverseTransaction(tx.id, 'Estorno manual').subscribe({
      next: () => this.loadTransactions(),
      error: err => this.error.set(extractErrorMessage(err))
    });
  }
}
