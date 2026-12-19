import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { ApiService } from '../../core/api.service';
import { AccountType, AccountView, CardView, Institution, InvoiceView } from '../../core/models';
import { extractErrorMessage, formatBRL, formatDateBR, formatMonthLabel } from '../../core/format';

@Component({
  selector: 'app-accounts',
  standalone: true,
  imports: [FormsModule],
  template: `
    <div class="page-header">
      <div>
        <h1>Contas e Cartões</h1>
        <p>Gerencie suas contas bancárias, cartões de crédito e conferência de faturas</p>
      </div>
      <div style="display: flex; gap: 8px; flex-wrap: wrap;">
        <button class="btn btn-ghost" (click)="openAccountModal()">+ Nova Conta</button>
        <button class="btn btn-primary" (click)="openCardModal()">+ Novo Cartão</button>
      </div>
    </div>

    @if (error()) {
      <div class="alert alert-error" style="margin-bottom: 16px;">{{ error() }}</div>
    }

    <h3 class="sub-heading">Contas</h3>
    <div class="grid-3" style="margin-bottom: 24px;">
      @for (acc of nonCardAccounts(); track acc.id) {
        <div class="card acc-card">
          <div style="display: flex; align-items: center; justify-content: space-between; gap: 8px;">
            <span class="acc-title">
              <span class="dot" [style.background]="acc.color"></span>
              {{ acc.name }}
            </span>
            <span class="badge badge-muted">{{ acc.institution }}</span>
          </div>
          <div class="acc-balance tabular" [class.text-expense]="acc.currentBalance < 0">
            {{ brl(acc.currentBalance) }}
          </div>
          <div class="text-soft" style="font-size: 12px;">
            {{ accountTypeLabel(acc.accountType) }} • Inicial: {{ brl(acc.initialBalance) }}
          </div>
        </div>
      }
    </div>

    <h3 class="sub-heading">Cartões de Crédito</h3>
    @if (cards().length === 0) {
      <div class="card empty-state" style="margin-bottom: 24px;">
        Nenhum cartão cadastrado ainda. Clique em <strong>+ Novo Cartão</strong> para importar faturas do Nubank ou Caixa.
      </div>
    } @else {
      <div class="grid-3" style="margin-bottom: 24px;">
        @for (card of cards(); track card.id) {
          <div class="card acc-card">
            <div style="display: flex; align-items: center; justify-content: space-between;">
              <span class="acc-title">
                <span class="dot" [style.background]="card.color"></span>
                {{ card.name }}
              </span>
              <span class="badge badge-primary">{{ card.issuer }}</span>
            </div>
            <div class="acc-balance tabular">{{ brl(card.currentInvoiceTotal) }}</div>
            <div class="text-soft" style="font-size: 12px;">
              Fecha dia {{ card.closingDay }} • Vence dia {{ card.dueDay }} • Limite {{ brl(card.creditLimit) }}
            </div>
            <button class="btn btn-ghost btn-sm" style="align-self: flex-start; margin-top: 6px;" (click)="loadInvoices(card)">
              Ver Faturas
            </button>
          </div>
        }
      </div>
    }

    @if (selectedCard(); as card) {
      <div class="card">
        <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px;">
          <h3 style="font-size: 16px; font-weight: 700;">Faturas — {{ card.name }}</h3>
          <button class="btn btn-ghost btn-sm" (click)="selectedCard.set(null)">Fechar</button>
        </div>

        @if (invoices().length === 0) {
          <div class="empty-state">Nenhuma fatura gerada para este cartão ainda.</div>
        } @else {
          <div class="table-wrap">
            <table class="data-table">
              <thead>
                <tr>
                  <th>Referência</th>
                  <th>Vencimento</th>
                  <th class="text-right">Calculado</th>
                  <th class="text-right">Oficial (consolidado)</th>
                  <th class="text-right">Divergência</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                @for (inv of invoices(); track inv.id) {
                  <tr>
                    <td class="fw-600">{{ monthLabel(inv.referenceMonth) }}</td>
                    <td class="tabular">{{ dateBR(inv.dueDate) }}</td>
                    <td class="text-right tabular">{{ brl(inv.calculatedTotal) }}</td>
                    <td class="text-right">
                      <input
                        class="input tabular"
                        type="number"
                        step="0.01"
                        style="max-width: 130px; text-align: right; display: inline-block;"
                        [ngModel]="inv.consolidatedTotal"
                        (blur)="saveConsolidated(inv, $any($event.target).value)"
                        placeholder="Informar"
                      />
                    </td>
                    <td class="text-right tabular fw-600" [class.text-expense]="inv.hasDivergence">
                      {{ inv.consolidatedTotal !== null ? brl(inv.divergence) : '—' }}
                    </td>
                    <td>
                      <span class="badge" [class]="inv.hasDivergence ? 'badge-warning' : 'badge-income'">
                        {{ inv.hasDivergence ? 'Divergente' : 'OK' }}
                      </span>
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
      </div>
    }

    <!-- Modal Conta -->
    @if (accountModal()) {
      <div class="modal-backdrop" (click)="accountModal.set(false)">
        <div class="modal" (click)="$event.stopPropagation()">
          <div class="modal-header">
            <h2>Nova Conta</h2>
            <button class="btn btn-ghost btn-sm" (click)="accountModal.set(false)">✕</button>
          </div>
          <form (ngSubmit)="saveAccount()" style="display: flex; flex-direction: column; gap: 12px;">
            <div class="field">
              <label>Nome</label>
              <input class="input" name="name" [(ngModel)]="accForm.name" placeholder="Ex.: Conta Corrente Caixa" required />
            </div>
            <div class="grid-2">
              <div class="field">
                <label>Instituição</label>
                <select class="select" name="inst" [(ngModel)]="accForm.institution">
                  <option value="NUBANK">Nubank</option>
                  <option value="CAIXA">Caixa</option>
                  <option value="OTHER">Outra</option>
                </select>
              </div>
              <div class="field">
                <label>Tipo</label>
                <select class="select" name="type" [(ngModel)]="accForm.accountType">
                  <option value="CHECKING">Conta corrente</option>
                  <option value="SAVINGS">Poupança / Reserva</option>
                  <option value="WALLET">Carteira</option>
                  <option value="INVESTMENT">Investimento</option>
                </select>
              </div>
            </div>
            <div class="field">
              <label>Saldo inicial (R$)</label>
              <input class="input tabular" type="number" step="0.01" name="bal" [(ngModel)]="accForm.initialBalance" />
            </div>
            <div style="display: flex; justify-content: flex-end; gap: 8px; margin-top: 6px;">
              <button type="button" class="btn btn-ghost" (click)="accountModal.set(false)">Cancelar</button>
              <button type="submit" class="btn btn-primary">Criar Conta</button>
            </div>
          </form>
        </div>
      </div>
    }

    <!-- Modal Cartão -->
    @if (cardModal()) {
      <div class="modal-backdrop" (click)="cardModal.set(false)">
        <div class="modal" (click)="$event.stopPropagation()">
          <div class="modal-header">
            <h2>Novo Cartão de Crédito</h2>
            <button class="btn btn-ghost btn-sm" (click)="cardModal.set(false)">✕</button>
          </div>
          <form (ngSubmit)="saveCard()" style="display: flex; flex-direction: column; gap: 12px;">
            <div class="field">
              <label>Apelido do cartão</label>
              <input class="input" name="cname" [(ngModel)]="cardForm.name" placeholder="Ex.: Cartão Nubank" required />
            </div>
            <div class="grid-2">
              <div class="field">
                <label>Emissor</label>
                <select class="select" name="issuer" [(ngModel)]="cardForm.issuer">
                  <option value="NUBANK">Nubank</option>
                  <option value="CAIXA">Caixa</option>
                  <option value="OTHER">Outro</option>
                </select>
              </div>
              <div class="field">
                <label>Últimos 4 dígitos (opcional)</label>
                <input class="input" name="last4" maxlength="4" [(ngModel)]="cardForm.lastFour" placeholder="1234" />
              </div>
            </div>
            <div class="grid-3">
              <div class="field">
                <label>Dia fechamento</label>
                <input class="input" type="number" min="1" max="31" name="closing" [(ngModel)]="cardForm.closingDay" required />
              </div>
              <div class="field">
                <label>Dia vencimento</label>
                <input class="input" type="number" min="1" max="31" name="due" [(ngModel)]="cardForm.dueDay" required />
              </div>
              <div class="field">
                <label>Limite (R$)</label>
                <input class="input tabular" type="number" step="0.01" name="limit" [(ngModel)]="cardForm.creditLimit" required />
              </div>
            </div>
            <div style="display: flex; justify-content: flex-end; gap: 8px; margin-top: 6px;">
              <button type="button" class="btn btn-ghost" (click)="cardModal.set(false)">Cancelar</button>
              <button type="submit" class="btn btn-primary">Criar Cartão</button>
            </div>
          </form>
        </div>
      </div>
    }
  `,
  styles: [`
    .sub-heading { font-size: 14px; font-weight: 700; color: var(--text-muted); margin-bottom: 10px; text-transform: uppercase; letter-spacing: 0.04em; }
    .acc-card { display: flex; flex-direction: column; gap: 8px; }
    .acc-title { display: inline-flex; align-items: center; gap: 8px; font-weight: 700; font-size: 15px; }
    .dot { width: 10px; height: 10px; border-radius: 50%; }
    .acc-balance { font-size: 24px; font-weight: 700; letter-spacing: -0.02em; }
  `]
})
export class AccountsComponent implements OnInit {
  private readonly api = inject(ApiService);

  readonly accounts = signal<AccountView[]>([]);
  readonly cards = signal<CardView[]>([]);
  readonly selectedCard = signal<CardView | null>(null);
  readonly invoices = signal<InvoiceView[]>([]);
  readonly accountModal = signal(false);
  readonly cardModal = signal(false);
  readonly error = signal<string | null>(null);

  accForm = { name: '', institution: 'NUBANK' as Institution, accountType: 'CHECKING' as AccountType, initialBalance: 0, color: '#3B82F6' };
  cardForm = { name: '', issuer: 'NUBANK' as Institution, lastFour: '', closingDay: 25, dueDay: 5, creditLimit: 0, color: '#8B5CF6' };

  brl = formatBRL;
  dateBR = formatDateBR;
  monthLabel = formatMonthLabel;

  nonCardAccounts(): AccountView[] {
    return this.accounts().filter(a => a.accountType !== 'CREDIT_CARD');
  }

  accountTypeLabel(t: AccountType): string {
    switch (t) {
      case 'CHECKING': return 'Conta corrente';
      case 'SAVINGS': return 'Reserva / Poupança';
      case 'WALLET': return 'Carteira';
      case 'INVESTMENT': return 'Investimento';
      default: return 'Cartão';
    }
  }

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    forkJoin({
      accounts: this.api.listAccounts(),
      cards: this.api.listCards()
    }).subscribe({
      next: ({ accounts, cards }) => {
        this.accounts.set(accounts);
        this.cards.set(cards);
      },
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  openAccountModal(): void {
    this.accForm = { name: '', institution: 'CAIXA', accountType: 'CHECKING', initialBalance: 0, color: '#0284C7' };
    this.accountModal.set(true);
  }

  saveAccount(): void {
    this.api.createAccount(this.accForm).subscribe({
      next: () => {
        this.accountModal.set(false);
        this.reload();
      },
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  openCardModal(): void {
    this.cardForm = { name: '', issuer: 'NUBANK', lastFour: '', closingDay: 25, dueDay: 5, creditLimit: 0, color: '#8B5CF6' };
    this.cardModal.set(true);
  }

  saveCard(): void {
    this.api.createCard(this.cardForm).subscribe({
      next: () => {
        this.cardModal.set(false);
        this.reload();
      },
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  loadInvoices(card: CardView): void {
    this.selectedCard.set(card);
    this.api.listInvoices(card.id).subscribe({
      next: list => this.invoices.set(list),
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  saveConsolidated(inv: InvoiceView, raw: string): void {
    const val = raw === '' ? null : Number(raw);
    this.api.consolidateInvoice(inv.id, { consolidatedTotal: val }).subscribe({
      next: () => {
        if (this.selectedCard()) this.loadInvoices(this.selectedCard()!);
      },
      error: err => this.error.set(extractErrorMessage(err))
    });
  }
}
