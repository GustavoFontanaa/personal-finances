import { TransactionType } from './models';

const BRL = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });

const MONTH_NAMES = [
  'Janeiro', 'Fevereiro', 'Março', 'Abril', 'Maio', 'Junho',
  'Julho', 'Agosto', 'Setembro', 'Outubro', 'Novembro', 'Dezembro'
];

export function formatBRL(value: number | null | undefined): string {
  return BRL.format(Number(value ?? 0));
}

export function currentMonthKey(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

export function shiftMonth(monthKey: string, delta: number): string {
  const [y, m] = monthKey.split('-').map(Number);
  const d = new Date(y, m - 1 + delta, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

export function formatMonthLabel(monthKey: string): string {
  const [y, m] = monthKey.split('-').map(Number);
  return `${MONTH_NAMES[m - 1] ?? ''} ${y}`;
}

export function formatShortMonth(monthKey: string): string {
  const [y, m] = monthKey.split('-').map(Number);
  return `${(MONTH_NAMES[m - 1] ?? '').slice(0, 3)}/${String(y).slice(2)}`;
}

export function formatDateBR(iso: string | null | undefined): string {
  if (!iso) return '—';
  const [y, m, d] = iso.slice(0, 10).split('-');
  return `${d}/${m}/${y}`;
}

export function txTypeLabel(type: TransactionType): string {
  switch (type) {
    case 'INCOME': return 'Receita';
    case 'EXPENSE': return 'Despesa';
    case 'TRANSFER': return 'Transferência';
    case 'CARD_PAYMENT': return 'Pagamento de fatura';
    case 'INVESTMENT_CONTRIBUTION': return 'Aporte';
    case 'INVESTMENT_REDEMPTION': return 'Resgate';
    case 'REVERSAL': return 'Estorno';
  }
}

export function extractErrorMessage(err: any, fallback = 'Ocorreu um erro. Tente novamente.'): string {
  return err?.error?.message || err?.message || fallback;
}
