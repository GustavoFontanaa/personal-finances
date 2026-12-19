import {
  AfterViewInit, Component, ElementRef, OnDestroy, ViewChild, inject, signal
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import {
  Chart, DoughnutController, ArcElement, BarController, BarElement,
  CategoryScale, LinearScale, Tooltip, Legend
} from 'chart.js';
import { ApiService } from '../../core/api.service';
import { MonthlySummary, MonthlyTrendPoint } from '../../core/models';
import {
  currentMonthKey, formatBRL, formatDateBR, formatMonthLabel,
  formatShortMonth, shiftMonth, txTypeLabel
} from '../../core/format';

Chart.register(
  DoughnutController, ArcElement, BarController, BarElement,
  CategoryScale, LinearScale, Tooltip, Legend
);

@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [RouterLink],
  template: `
    <div class="page-header">
      <div>
        <h1>Visão do Mês</h1>
        <p>Resumo direto das suas contas, faturas e orçamento</p>
      </div>
      <div class="header-actions">
        <div class="month-picker">
          <button class="btn btn-ghost btn-sm" (click)="changeMonth(-1)">‹</button>
          <span class="month-label">{{ monthLabel() }}</span>
          <button class="btn btn-ghost btn-sm" (click)="changeMonth(1)">›</button>
        </div>
        <a routerLink="/importar" class="btn btn-primary">+ Importar Arquivos</a>
      </div>
    </div>

    @if (error()) {
      <div class="alert alert-error" style="margin-bottom: 16px;">{{ error() }}</div>
    }

    @if (summary(); as s) {
      @if (s.divergenceCount > 0) {
        <div class="alert alert-warning" style="margin-bottom: 16px;">
          <span>
            <strong>Atenção:</strong> {{ s.divergenceCount }} fatura(s) neste mês têm divergência entre a soma calculada e o valor oficial informado.
            <a routerLink="/contas" style="text-decoration: underline; font-weight: 600;">Conferir faturas</a>
          </span>
        </div>
      }

      <div class="grid-4" style="margin-bottom: 20px;">
        <div class="card kpi">
          <span class="kpi-label">Saldo em Contas</span>
          <span class="kpi-value tabular">{{ brl(s.liquidBalance) }}</span>
          <span class="kpi-sub">Contas correntes, carteira e reserva</span>
        </div>
        <div class="card kpi">
          <span class="kpi-label">Receitas</span>
          <span class="kpi-value tabular text-income">{{ brl(s.totalIncome) }}</span>
          <span class="kpi-sub">Entradas reais no mês</span>
        </div>
        <div class="card kpi">
          <span class="kpi-label">Despesas</span>
          <span class="kpi-value tabular text-expense">{{ brl(s.totalExpense) }}</span>
          <span class="kpi-sub">Resultado: <strong [class]="s.netResult >= 0 ? 'text-income' : 'text-expense'">{{ brl(s.netResult) }}</strong></span>
        </div>
        <div class="card kpi">
          <span class="kpi-label">Faturas do Mês</span>
          <span class="kpi-value tabular">{{ brl(s.currentInvoicesTotal) }}</span>
          <span class="kpi-sub">{{ s.invoices.length }} fatura(s) registrada(s)</span>
        </div>
      </div>

      <div class="grid-2" style="margin-bottom: 20px;">
        <div class="card">
          <h3 class="section-title">Despesas por Categoria</h3>
          <div class="chart-box">
            @if (s.expensesByCategory.length > 0) {
              <canvas #categoryCanvas></canvas>
            } @else {
              <div class="empty-state">Nenhuma despesa registrada neste mês ainda.<br><a routerLink="/importar" style="color: var(--primary); font-weight: 600;">Importe seu primeiro extrato →</a></div>
            }
          </div>
        </div>
        <div class="card">
          <h3 class="section-title">Receitas vs Despesas (6 meses)</h3>
          <div class="chart-box">
            <canvas #trendCanvas></canvas>
          </div>
        </div>
      </div>

      <div class="grid-2">
        <div class="card">
          <div class="section-head">
            <h3 class="section-title">Orçamento por Categoria</h3>
            <a routerLink="/categorias" class="link-sm">Editar limites</a>
          </div>
          @if (s.expensesByCategory.length === 0) {
            <div class="empty-state">Os gastos aparecerão aqui agrupados por categoria.</div>
          } @else {
            <div class="budget-list">
              @for (item of s.expensesByCategory; track item.name) {
                <div class="budget-item">
                  <div class="budget-row">
                    <span class="budget-name">
                      <span class="swatch" [style.background]="item.color"></span>
                      {{ item.name }}
                    </span>
                    <span class="tabular fw-600">
                      {{ brl(item.spent) }}
                      @if (item.budget) {
                        <span class="text-soft" style="font-weight: 400;"> / {{ brl(item.budget) }}</span>
                      }
                    </span>
                  </div>
                  @if (item.budget) {
                    <div class="bar-track">
                      <div
                        class="bar-fill"
                        [class.ok]="item.status === 'OK'"
                        [class.warning]="item.status === 'WARNING'"
                        [class.exceeded]="item.status === 'EXCEEDED'"
                        [style.width.%]="clampPct(item.percentage)"
                      ></div>
                    </div>
                  }
                </div>
              }
            </div>
          }
        </div>

        <div class="card">
          <div class="section-head">
            <h3 class="section-title">Últimos Lançamentos</h3>
            <a routerLink="/lancamentos" class="link-sm">Ver todos</a>
          </div>
          @if (s.recentTransactions.length === 0) {
            <div class="empty-state">Sem lançamentos neste mês.</div>
          } @else {
            <div class="table-wrap">
              <table class="data-table">
                <tbody>
                  @for (tx of s.recentTransactions; track tx.id) {
                    <tr>
                      <td>
                        <div class="fw-600">{{ tx.description }}</div>
                        <div class="text-soft" style="font-size: 11px;">
                          {{ dateBR(tx.competenceDate) }} • {{ tx.categoryName || labelType(tx.transactionType) }}
                        </div>
                      </td>
                      <td class="text-right tabular fw-600"
                          [class.text-income]="tx.transactionType === 'INCOME'"
                          [class.text-expense]="tx.transactionType === 'EXPENSE'">
                        {{ tx.transactionType === 'INCOME' ? '+' : (tx.transactionType === 'EXPENSE' ? '-' : '') }}{{ brl(tx.amount) }}
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </div>
      </div>
    } @else if (loading()) {
      <div class="card empty-state">Carregando resumo do mês...</div>
    }
  `,
  styles: [`
    .header-actions { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
    .month-picker {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      background: #fff;
      border: 1px solid var(--border);
      border-radius: 10px;
      padding: 4px 6px;
    }
    .month-label { min-width: 132px; text-align: center; font-weight: 600; font-size: 13px; }
    .kpi { display: flex; flex-direction: column; gap: 6px; }
    .kpi-label { font-size: 12px; font-weight: 600; color: var(--text-soft); text-transform: uppercase; letter-spacing: 0.03em; }
    .kpi-value { font-size: 24px; font-weight: 700; letter-spacing: -0.02em; }
    .kpi-sub { font-size: 12px; color: var(--text-soft); }
    .section-title { font-size: 15px; font-weight: 700; margin-bottom: 14px; }
    .section-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 14px; }
    .section-head .section-title { margin-bottom: 0; }
    .link-sm { font-size: 12px; font-weight: 600; color: var(--primary); }
    .chart-box { position: relative; height: 240px; display: flex; align-items: center; justify-content: center; }
    .budget-list { display: flex; flex-direction: column; gap: 13px; }
    .budget-row { display: flex; justify-content: space-between; align-items: center; font-size: 13px; margin-bottom: 5px; gap: 8px; }
    .budget-name { display: inline-flex; align-items: center; gap: 8px; font-weight: 500; }
    .swatch { width: 10px; height: 10px; border-radius: 3px; flex-shrink: 0; }
    .bar-track { height: 7px; background: var(--surface-muted); border-radius: 999px; overflow: hidden; }
    .bar-fill { height: 100%; border-radius: 999px; transition: width 0.25s ease; }
    .bar-fill.ok { background: var(--income); }
    .bar-fill.warning { background: var(--warning); }
    .bar-fill.exceeded { background: var(--expense); }
  `]
})
export class DashboardComponent implements AfterViewInit, OnDestroy {
  private readonly api = inject(ApiService);

  @ViewChild('categoryCanvas') categoryCanvas?: ElementRef<HTMLCanvasElement>;
  @ViewChild('trendCanvas') trendCanvas?: ElementRef<HTMLCanvasElement>;

  readonly month = signal(currentMonthKey());
  readonly summary = signal<MonthlySummary | null>(null);
  readonly trend = signal<MonthlyTrendPoint[]>([]);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);

  private categoryChart?: Chart;
  private trendChart?: Chart;

  brl = formatBRL;
  dateBR = formatDateBR;
  labelType = txTypeLabel;

  monthLabel(): string {
    return formatMonthLabel(this.month());
  }

  clampPct(val: number): number {
    return Math.min(100, Math.max(0, Number(val || 0)));
  }

  ngAfterViewInit(): void {
    this.loadData();
  }

  ngOnDestroy(): void {
    this.categoryChart?.destroy();
    this.trendChart?.destroy();
  }

  changeMonth(delta: number): void {
    this.month.set(shiftMonth(this.month(), delta));
    this.loadData();
  }

  private loadData(): void {
    this.loading.set(true);
    this.error.set(null);
    forkJoin({
      summary: this.api.getMonthlySummary(this.month()),
      trend: this.api.getTrend(6, this.month())
    }).subscribe({
      next: ({ summary, trend }) => {
        this.summary.set(summary);
        this.trend.set(trend);
        this.loading.set(false);
        setTimeout(() => this.renderCharts(), 0);
      },
      error: () => {
        this.loading.set(false);
        this.error.set('Não foi possível carregar o resumo do mês.');
      }
    });
  }

  private renderCharts(): void {
    const s = this.summary();
    this.categoryChart?.destroy();
    if (s && s.expensesByCategory.length > 0 && this.categoryCanvas?.nativeElement) {
      this.categoryChart = new Chart(this.categoryCanvas.nativeElement, {
        type: 'doughnut',
        data: {
          labels: s.expensesByCategory.map(c => c.name),
          datasets: [{
            data: s.expensesByCategory.map(c => Number(c.spent)),
            backgroundColor: s.expensesByCategory.map(c => c.color),
            borderWidth: 2,
            borderColor: '#ffffff'
          }]
        },
        options: {
          responsive: true,
          maintainAspectRatio: false,
          cutout: '62%',
          plugins: {
            legend: { position: 'right', labels: { boxWidth: 12, font: { size: 12 } } }
          }
        }
      });
    }

    this.trendChart?.destroy();
    if (this.trendCanvas?.nativeElement) {
      const points = this.trend();
      this.trendChart = new Chart(this.trendCanvas.nativeElement, {
        type: 'bar',
        data: {
          labels: points.map(p => formatShortMonth(p.month)),
          datasets: [
            {
              label: 'Receitas',
              data: points.map(p => Number(p.income)),
              backgroundColor: '#10B981',
              borderRadius: 6
            },
            {
              label: 'Despesas',
              data: points.map(p => Number(p.expense)),
              backgroundColor: '#EF4444',
              borderRadius: 6
            }
          ]
        },
        options: {
          responsive: true,
          maintainAspectRatio: false,
          plugins: { legend: { position: 'bottom' } },
          scales: {
            y: { beginAtZero: true }
          }
        }
      });
    }
  }
}
