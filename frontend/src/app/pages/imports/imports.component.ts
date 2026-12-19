import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { ApiService, UploadMetaItem } from '../../core/api.service';
import {
  AccountView, BatchDetailView, BatchSummaryView, CardView, Category,
  ImportFileView, StagingRowView, TransactionType
} from '../../core/models';
import { extractErrorMessage, formatBRL, formatDateBR, txTypeLabel } from '../../core/format';

interface PendingFile {
  file: File;
  targetType: 'ACCOUNT' | 'CARD';
  targetId: string;
  bankHint: string;
  pdfPassword: string;
  isPdf: boolean;
}

@Component({
  selector: 'app-imports',
  standalone: true,
  imports: [FormsModule],
  template: `
    <div class="page-header">
      <div>
        <h1>Importar Arquivos</h1>
        <p>Envie faturas e extratos em PDF (com senha opcional), CSV ou OFX — revise tudo antes de gravar</p>
      </div>
    </div>

    @if (error()) {
      <div class="alert alert-error" style="margin-bottom: 16px;">{{ error() }}</div>
    }
    @if (success()) {
      <div class="alert alert-success" style="margin-bottom: 16px;">{{ success() }}</div>
    }

    <!-- Etapa 1: Upload em Lote -->
    <div class="card" style="margin-bottom: 20px;">
      <div class="step-head">
        <span class="step-badge">1</span>
        <div>
          <h3>Enviar faturas ou extratos</h3>
          <p class="text-soft" style="font-size: 12px;">
            Recomendação: <strong>OFX</strong> (extrato) → <strong>CSV</strong> (fatura) → <strong>PDF</strong> (com senha opcional). Nenhum arquivo bruto é salvo no servidor.
          </p>
        </div>
      </div>

      <div
        class="dropzone"
        (dragover)="onDragOver($event)"
        (drop)="onDrop($event)"
        (click)="fileInput.click()"
      >
        <input #fileInput type="file" multiple accept=".ofx,.qfx,.csv,.txt,.pdf" hidden (change)="onFileSelect($event)" />
        <div class="fw-600" style="font-size: 15px;">Clique para selecionar ou arraste seus arquivos aqui</div>
        <div class="text-soft" style="font-size: 12px; margin-top: 4px;">Suporta OFX, CSV e PDF (Caixa Econômica Federal e Nubank) • até 15 MB por arquivo</div>
      </div>

      @if (pendingFiles().length > 0) {
        <div class="pending-list">
          @for (item of pendingFiles(); track item.file.name + $index; let i = $index) {
            <div class="pending-row">
              <div class="pending-name">
                <span class="badge badge-info">{{ ext(item.file.name) }}</span>
                <span class="fw-600">{{ item.file.name }}</span>
              </div>

              <div class="pending-controls">
                <select class="select" [(ngModel)]="item.targetType" (ngModelChange)="onTargetTypeChange(i)">
                  <option value="ACCOUNT">Conta</option>
                  <option value="CARD">Cartão de crédito</option>
                </select>

                @if (item.targetType === 'ACCOUNT') {
                  <select class="select" [(ngModel)]="item.targetId">
                    @for (acc of bankAccounts(); track acc.id) {
                      <option [value]="acc.id">{{ acc.name }}</option>
                    }
                  </select>
                } @else {
                  <select class="select" [(ngModel)]="item.targetId">
                    @if (cards().length === 0) {
                      <option value="">Cadastre um cartão em Contas e Cartões</option>
                    }
                    @for (card of cards(); track card.id) {
                      <option [value]="card.id">{{ card.name }}</option>
                    }
                  </select>
                }

                <select class="select" [(ngModel)]="item.bankHint" style="max-width: 130px;">
                  <option value="">Auto</option>
                  <option value="NUBANK">Nubank</option>
                  <option value="CAIXA">Caixa</option>
                  <option value="OTHER">Outro</option>
                </select>

                @if (item.isPdf) {
                  <input
                    class="input"
                    type="password"
                    [(ngModel)]="item.pdfPassword"
                    placeholder="Senha PDF (opcional)"
                    style="max-width: 170px;"
                  />
                }

                <button class="btn btn-ghost btn-sm" (click)="removePending(i)">Remover</button>
              </div>
            </div>
          }
        </div>

        <div style="display: flex; justify-content: flex-end; gap: 10px; margin-top: 16px;">
          <button class="btn btn-ghost" (click)="clearPending()">Limpar</button>
          <button class="btn btn-primary" (click)="analyzeFiles()" [disabled]="uploading()">
            {{ uploading() ? 'Analisando em memória...' : 'Analisar Arquivos →' }}
          </button>
        </div>
      }
    </div>

    <!-- Etapa 2 & 3: Prévia e Revisão (Staging) -->
    @if (activeBatch(); as batch) {
      <div class="card" style="margin-bottom: 20px;">
        <div class="step-head" style="justify-content: space-between; flex-wrap: wrap; gap: 12px;">
          <div style="display: flex; align-items: center; gap: 12px;">
            <span class="step-badge">2</span>
            <div>
              <h3>Prévia do Lote</h3>
              <p class="text-soft" style="font-size: 12px;">
                Status: <span class="badge" [class]="statusBadge(batch.status)">{{ statusLabel(batch.status) }}</span>
                • {{ batch.summary }}
              </p>
            </div>
          </div>

          <div class="pill-row">
            <span class="badge badge-muted">Total: {{ batch.totalRows }}</span>
            <span class="badge badge-income">Novos: {{ batch.newRows }}</span>
            <span class="badge badge-warning">Duplicados: {{ batch.duplicateRows }}</span>
            @if (batch.uncategorizedRows > 0) {
              <span class="badge badge-expense">Sem categoria: {{ batch.uncategorizedRows }}</span>
            }
          </div>
        </div>

        <!-- File reconciliation cards -->
        <div class="file-summary-grid">
          @for (file of batch.files; track file.id) {
            <div class="file-box" [class.has-warn]="file.hasDivergence || file.alreadyImported">
              <div style="display: flex; justify-content: space-between; gap: 8px; align-items: center;">
                <strong>{{ file.originalFilename }}</strong>
                <span class="badge badge-info">{{ file.fileFormat }} • {{ file.bankHint || 'AUTO' }}</span>
              </div>
              <div class="file-metrics tabular">
                <span>Soma selecionada: <strong>{{ brl(file.calculatedTotal) }}</strong></span>
                @if (file.targetCardId && batch.status === 'STAGING') {
                  <label class="inline-total">
                    Valor oficial:
                    <input
                      class="input"
                      type="number"
                      step="0.01"
                      [ngModel]="file.statementTotal"
                      (blur)="saveStatementTotal(batch.id, file, $any($event.target).value)"
                      placeholder="Ex.: 1250.40"
                    />
                  </label>
                } @else if (file.statementTotal !== null) {
                  <span>Valor oficial: <strong>{{ brl(file.statementTotal) }}</strong></span>
                }
              </div>
              @if (file.hasDivergence) {
                <div class="alert alert-warning" style="margin-top: 8px; padding: 8px 10px;">
                  Divergência de <strong>{{ brl(file.divergence) }}</strong> entre a soma e o valor oficial da fatura.
                </div>
              }
              @if (file.warnings) {
                <div class="text-soft" style="font-size: 11px; margin-top: 6px;">{{ file.warnings }}</div>
              }
            </div>
          }
        </div>

        <div class="table-wrap" style="margin-top: 14px;">
          <table class="data-table">
            <thead>
              <tr>
                <th>Importar</th>
                <th>Data</th>
                <th>Descrição</th>
                <th>Tipo</th>
                <th>Categoria</th>
                <th class="text-right">Valor</th>
              </tr>
            </thead>
            <tbody>
              @for (row of batch.rows; track row.id) {
                <tr [class.row-skip]="row.action === 'SKIP'" [class.row-dup]="row.duplicate">
                  <td>
                    <input
                      type="checkbox"
                      [checked]="row.action === 'IMPORT'"
                      [disabled]="batch.status !== 'STAGING'"
                      (change)="toggleRowAction(batch.id, row, $any($event.target).checked)"
                    />
                  </td>
                  <td class="tabular" style="white-space: nowrap;">
                    {{ dateBR(row.transactionDate) }}
                  </td>
                  <td>
                    <div class="fw-600">{{ row.description }}</div>
                    <div class="row-tags">
                      <span class="text-soft" style="font-size: 11px;">{{ row.filename }}</span>
                      @if (row.installmentTotal) {
                        <span class="badge badge-primary">Parcela {{ row.installmentNumber }}/{{ row.installmentTotal }}</span>
                      }
                      @if (row.duplicate) {
                        <span class="badge badge-warning">{{ row.duplicateReason || 'Duplicado' }}</span>
                      }
                      @if (row.matchedCounterpartStagingId) {
                        <span class="badge badge-info">Vínculo automático</span>
                      }
                    </div>
                  </td>
                  <td>
                    <select
                      class="select select-sm"
                      [ngModel]="row.suggestedType"
                      [disabled]="batch.status !== 'STAGING'"
                      (ngModelChange)="updateRowType(batch.id, row, $event)"
                    >
                      <option value="EXPENSE">Despesa</option>
                      <option value="INCOME">Receita</option>
                      <option value="TRANSFER">Transferência</option>
                      <option value="CARD_PAYMENT">Pagto. Fatura</option>
                    </select>
                  </td>
                  <td>
                    @if (row.suggestedType === 'EXPENSE' || row.suggestedType === 'INCOME') {
                      <div class="cat-cell">
                        <select
                          class="select select-sm"
                          [class.needs-cat]="!row.suggestedCategoryId && row.action === 'IMPORT'"
                          [ngModel]="row.suggestedCategoryId || ''"
                          [disabled]="batch.status !== 'STAGING'"
                          (ngModelChange)="updateRowCategory(batch.id, row, $event)"
                        >
                          <option value="">Sem categoria</option>
                          @for (cat of categoriesFor(row.suggestedType); track cat.id) {
                            <option [value]="cat.id">{{ cat.name }}</option>
                          }
                        </select>
                        @if (batch.status === 'STAGING' && row.suggestedCategoryId && !row.matchedRuleId) {
                          <button
                            class="btn btn-ghost btn-sm"
                            title="Criar regra automática com base nesta descrição"
                            (click)="createRuleFromRow(batch.id, row)"
                          >
                            + Regra
                          </button>
                        }
                      </div>
                    } @else {
                      <span class="text-soft" style="font-size: 12px;">—</span>
                    }
                  </td>
                  <td class="text-right tabular fw-600"
                      [class.text-income]="row.amount > 0"
                      [class.text-expense]="row.amount < 0">
                    {{ brl(row.amount) }}
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>

        <div class="batch-actions">
          @if (batch.status === 'STAGING') {
            <button class="btn btn-success" (click)="confirmBatch(batch.id)" [disabled]="confirming()">
              {{ confirming() ? 'Confirmando...' : 'Confirmar Importação no Razão' }}
            </button>
          } @else if (batch.status === 'CONFIRMED') {
            <button class="btn btn-danger" (click)="revertBatch(batch.id)">
              Reverter Lote Completo
            </button>
          }
          <button class="btn btn-ghost" (click)="activeBatch.set(null)">Fechar prévia</button>
        </div>
      </div>
    }

    <!-- Histórico de Lotes -->
    <div class="card">
      <h3 style="font-size: 15px; font-weight: 700; margin-bottom: 12px;">Histórico de Importações</h3>
      @if (batches().length === 0) {
        <div class="empty-state">Nenhuma importação realizada ainda.</div>
      } @else {
        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>Arquivos</th>
                <th>Resumo</th>
                <th>Status</th>
                <th class="text-right">Ações</th>
              </tr>
            </thead>
            <tbody>
              @for (b of batches(); track b.id) {
                <tr>
                  <td>
                    <div class="fw-600">{{ b.filenames.join(', ') }}</div>
                    <div class="text-soft" style="font-size: 11px;">{{ formatTimestamp(b.createdAt) }}</div>
                  </td>
                  <td>{{ b.summary }}</td>
                  <td><span class="badge" [class]="statusBadge(b.status)">{{ statusLabel(b.status) }}</span></td>
                  <td class="text-right">
                    <div style="display: inline-flex; gap: 6px;">
                      <button class="btn btn-ghost btn-sm" (click)="openBatch(b.id)">
                        {{ b.status === 'STAGING' ? 'Revisar' : 'Ver' }}
                      </button>
                      @if (b.status === 'CONFIRMED') {
                        <button class="btn btn-danger btn-sm" (click)="revertBatch(b.id)">Reverter</button>
                      }
                    </div>
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }
    </div>
  `,
  styles: [`
    .step-head { display: flex; align-items: center; gap: 12px; margin-bottom: 16px; }
    .step-badge {
      width: 28px; height: 28px; border-radius: 50%; background: var(--primary); color: #fff;
      font-weight: 700; font-size: 13px; display: flex; align-items: center; justify-content: center; flex-shrink: 0;
    }
    .dropzone {
      border: 2px dashed var(--border-strong);
      border-radius: 14px;
      padding: 32px 20px;
      text-align: center;
      cursor: pointer;
      background: var(--bg);
      transition: border-color 0.15s ease, background 0.15s ease;
    }
    .dropzone:hover { border-color: var(--primary); background: var(--primary-soft); }
    .pending-list { display: flex; flex-direction: column; gap: 10px; margin-top: 16px; }
    .pending-row {
      display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between;
      gap: 10px; padding: 12px; border: 1px solid var(--border); border-radius: 10px; background: #fff;
    }
    .pending-name { display: flex; align-items: center; gap: 8px; }
    .pending-controls { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
    .pending-controls .select, .pending-controls .input { width: auto; min-width: 120px; }
    .pill-row { display: flex; gap: 8px; flex-wrap: wrap; }
    .file-summary-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(300px, 1fr)); gap: 12px; }
    .file-box { border: 1px solid var(--border); border-radius: 10px; padding: 12px 14px; background: var(--bg); }
    .file-box.has-warn { border-color: #f59e0b; background: #fffbeb; }
    .file-metrics { display: flex; flex-wrap: wrap; gap: 14px; align-items: center; margin-top: 8px; font-size: 13px; }
    .inline-total { display: inline-flex; align-items: center; gap: 6px; font-size: 12px; color: var(--text-muted); }
    .inline-total .input { width: 120px; padding: 4px 8px; }
    .row-tags { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; margin-top: 3px; }
    .row-skip td { opacity: 0.48; }
    .row-dup td { background: #fffbeb; }
    .select-sm { padding: 5px 8px; font-size: 12px; }
    .cat-cell { display: flex; align-items: center; gap: 6px; }
    .needs-cat { border-color: #f59e0b; background: #fffbeb; }
    .batch-actions { display: flex; justify-content: flex-end; gap: 10px; margin-top: 18px; }
  `]
})
export class ImportsComponent implements OnInit {
  private readonly api = inject(ApiService);

  readonly accounts = signal<AccountView[]>([]);
  readonly cards = signal<CardView[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly batches = signal<BatchSummaryView[]>([]);
  readonly pendingFiles = signal<PendingFile[]>([]);
  readonly activeBatch = signal<BatchDetailView | null>(null);

  readonly uploading = signal(false);
  readonly confirming = signal(false);
  readonly error = signal<string | null>(null);
  readonly success = signal<string | null>(null);

  brl = formatBRL;
  dateBR = formatDateBR;
  labelType = txTypeLabel;

  bankAccounts(): AccountView[] {
    return this.accounts().filter(a => a.accountType !== 'CREDIT_CARD');
  }

  categoriesFor(type: TransactionType): Category[] {
    const kind = type === 'INCOME' ? 'INCOME' : 'EXPENSE';
    return this.categories().filter(c => c.kind === kind && c.active);
  }

  ngOnInit(): void {
    this.loadCatalogs();
  }

  private loadCatalogs(): void {
    forkJoin({
      accounts: this.api.listAccounts(),
      cards: this.api.listCards(),
      categories: this.api.listCategories(),
      batches: this.api.listBatches()
    }).subscribe(({ accounts, cards, categories, batches }) => {
      this.accounts.set(accounts);
      this.cards.set(cards);
      this.categories.set(categories);
      this.batches.set(batches);
    });
  }

  onDragOver(e: DragEvent): void {
    e.preventDefault();
  }

  onDrop(e: DragEvent): void {
    e.preventDefault();
    if (e.dataTransfer?.files?.length) {
      this.addFiles(Array.from(e.dataTransfer.files));
    }
  }

  onFileSelect(e: Event): void {
    const input = e.target as HTMLInputElement;
    if (input.files?.length) {
      this.addFiles(Array.from(input.files));
      input.value = '';
    }
  }

  private addFiles(files: File[]): void {
    const defaultAccount = this.bankAccounts()[0]?.id ?? '';
    const defaultCard = this.cards()[0]?.id ?? '';
    const added: PendingFile[] = files.map(file => {
      const lower = file.name.toLowerCase();
      const isCard = (lower.includes('fatura') || lower.includes('cartao') || lower.includes('cartão')) && !!defaultCard;
      const bankHint = lower.includes('nu') ? 'NUBANK' : (lower.includes('caixa') || lower.includes('cef') ? 'CAIXA' : '');
      return {
        file,
        targetType: isCard ? 'CARD' : 'ACCOUNT',
        targetId: isCard ? defaultCard : defaultAccount,
        bankHint,
        pdfPassword: '',
        isPdf: lower.endsWith('.pdf')
      };
    });
    this.pendingFiles.update(list => [...list, ...added]);
  }

  onTargetTypeChange(index: number): void {
    const list = [...this.pendingFiles()];
    const item = list[index];
    item.targetId = item.targetType === 'CARD'
      ? (this.cards()[0]?.id ?? '')
      : (this.bankAccounts()[0]?.id ?? '');
    this.pendingFiles.set(list);
  }

  removePending(index: number): void {
    this.pendingFiles.update(list => list.filter((_, i) => i !== index));
  }

  clearPending(): void {
    this.pendingFiles.set([]);
  }

  analyzeFiles(): void {
    this.error.set(null);
    this.success.set(null);
    const pending = this.pendingFiles();
    if (pending.some(p => !p.targetId)) {
      this.error.set('Selecione a conta ou cartão de destino para todos os arquivos.');
      return;
    }

    const metas: UploadMetaItem[] = pending.map(p => ({
      targetAccountId: p.targetType === 'ACCOUNT' ? p.targetId : null,
      targetCardId: p.targetType === 'CARD' ? p.targetId : null,
      bankHint: p.bankHint || null,
      pdfPassword: p.pdfPassword || null
    }));

    this.uploading.set(true);
    this.api.uploadBatch(pending.map(p => p.file), metas).subscribe({
      next: batch => {
        this.uploading.set(false);
        this.pendingFiles.set([]);
        this.activeBatch.set(batch);
        this.refreshBatches();
        this.success.set('Arquivos analisados! Revise os itens abaixo e clique em "Confirmar Importação".');
      },
      error: err => {
        this.uploading.set(false);
        this.error.set(extractErrorMessage(err, 'Erro ao analisar arquivos.'));
      }
    });
  }

  openBatch(batchId: string): void {
    this.error.set(null);
    this.api.getBatch(batchId).subscribe({
      next: detail => this.activeBatch.set(detail),
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  toggleRowAction(batchId: string, row: StagingRowView, checked: boolean): void {
    this.api.updateStagingRow(batchId, row.id, { action: checked ? 'IMPORT' : 'SKIP' }).subscribe({
      next: () => this.openBatch(batchId),
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  updateRowType(batchId: string, row: StagingRowView, suggestedType: TransactionType): void {
    this.api.updateStagingRow(batchId, row.id, { suggestedType }).subscribe({
      next: () => this.openBatch(batchId),
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  updateRowCategory(batchId: string, row: StagingRowView, categoryId: string): void {
    this.api.updateStagingRow(batchId, row.id, { categoryId: categoryId || null }).subscribe({
      next: () => this.openBatch(batchId),
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  createRuleFromRow(batchId: string, row: StagingRowView): void {
    if (!row.suggestedCategoryId) return;
    const suggestion = window.prompt(
      'Texto para identificar próximos lançamentos parecidos:',
      row.description.slice(0, 24)
    );
    if (!suggestion) return;
    this.api.updateStagingRow(batchId, row.id, {
      categoryId: row.suggestedCategoryId,
      createRule: true,
      rulePattern: suggestion,
      ruleMatchType: 'CONTAINS'
    }).subscribe({
      next: () => {
        this.success.set(`Regra criada para "${suggestion}" e aplicada neste lote!`);
        this.openBatch(batchId);
      },
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  saveStatementTotal(batchId: string, file: ImportFileView, rawVal: string): void {
    const val = rawVal === '' ? null : Number(rawVal);
    this.api.updateFileStatementTotal(batchId, file.id, Number.isNaN(val as number) ? null : val).subscribe({
      next: () => this.openBatch(batchId),
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  confirmBatch(batchId: string): void {
    this.confirming.set(true);
    this.error.set(null);
    this.api.confirmBatch(batchId).subscribe({
      next: detail => {
        this.confirming.set(false);
        this.activeBatch.set(detail);
        this.refreshBatches();
        this.success.set('Lote confirmado com sucesso! Os lançamentos já aparecem na Visão do Mês.');
      },
      error: err => {
        this.confirming.set(false);
        this.error.set(extractErrorMessage(err));
      }
    });
  }

  revertBatch(batchId: string): void {
    if (!window.confirm('Deseja reverter todos os lançamentos deste lote? Isso criará estornos preservando o histórico.')) {
      return;
    }
    this.api.revertBatch(batchId).subscribe({
      next: detail => {
        this.activeBatch.set(detail);
        this.refreshBatches();
        this.success.set('Lote revertido com sucesso.');
      },
      error: err => this.error.set(extractErrorMessage(err))
    });
  }

  private refreshBatches(): void {
    this.api.listBatches().subscribe(b => this.batches.set(b));
  }

  ext(name: string): string {
    const parts = name.split('.');
    return (parts[parts.length - 1] || 'FILE').toUpperCase();
  }

  statusLabel(status: string): string {
    switch (status) {
      case 'STAGING': return 'Em revisão';
      case 'CONFIRMED': return 'Confirmado';
      case 'REVERTED': return 'Revertido';
      default: return status;
    }
  }

  statusBadge(status: string): string {
    switch (status) {
      case 'STAGING': return 'badge-warning';
      case 'CONFIRMED': return 'badge-income';
      case 'REVERTED': return 'badge-muted';
      default: return 'badge-expense';
    }
  }

  formatTimestamp(iso: string): string {
    return new Date(iso).toLocaleString('pt-BR');
  }
}
