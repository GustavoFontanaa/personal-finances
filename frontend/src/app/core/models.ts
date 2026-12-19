export type AccountType = 'CHECKING' | 'WALLET' | 'SAVINGS' | 'INVESTMENT' | 'CREDIT_CARD';
export type Institution = 'NUBANK' | 'CAIXA' | 'OTHER' | 'SYSTEM';
export type CategoryKind = 'INCOME' | 'EXPENSE';
export type TransactionType =
  | 'INCOME'
  | 'EXPENSE'
  | 'TRANSFER'
  | 'CARD_PAYMENT'
  | 'INVESTMENT_CONTRIBUTION'
  | 'INVESTMENT_REDEMPTION'
  | 'REVERSAL';
export type TransactionStatus = 'CONFIRMED' | 'REVERSED';
export type InvoiceStatus = 'OPEN' | 'CLOSED' | 'PAID';
export type BatchStatus = 'STAGING' | 'CONFIRMED' | 'REVERTED' | 'FAILED';
export type StagingAction = 'IMPORT' | 'SKIP';
export type RuleMatchType = 'CONTAINS' | 'REGEX';

export interface UserInfo {
  id: string;
  email: string;
  name: string;
}

export interface AccountView {
  id: string;
  name: string;
  accountType: AccountType;
  institution: Institution;
  initialBalance: number;
  currentBalance: number;
  color: string;
  active: boolean;
}

export interface Category {
  id: string;
  name: string;
  kind: CategoryKind;
  color: string;
  icon: string;
  monthlyBudget: number | null;
  active: boolean;
}

export interface CardView {
  id: string;
  accountId: string;
  name: string;
  issuer: Institution;
  lastFour: string | null;
  closingDay: number;
  dueDay: number;
  creditLimit: number;
  color: string;
  active: boolean;
  currentInvoiceTotal: number;
  currentReferenceMonth: string;
}

export interface InvoiceView {
  id: string;
  cardId: string;
  cardName: string;
  referenceMonth: string;
  closingDate: string;
  dueDate: string;
  calculatedTotal: number;
  consolidatedTotal: number | null;
  divergence: number;
  hasDivergence: boolean;
  status: InvoiceStatus;
  notes: string | null;
}

export interface TransactionView {
  id: string;
  sourceAccountId: string;
  sourceAccountName: string;
  destinationAccountId: string;
  destinationAccountName: string;
  categoryId: string | null;
  categoryName: string | null;
  categoryColor: string | null;
  description: string;
  amount: number;
  competenceDate: string;
  cashDate: string;
  transactionType: TransactionType;
  status: TransactionStatus;
  cardInvoiceId: string | null;
  importBatchId: string | null;
  installmentNumber: number | null;
  installmentTotal: number | null;
  notes: string | null;
  createdAt: string;
}

export interface CategoryBreakdown {
  categoryId: string | null;
  name: string;
  color: string;
  spent: number;
  budget: number | null;
  percentage: number;
  status: 'OK' | 'WARNING' | 'EXCEEDED' | 'NO_BUDGET';
}

export interface MonthlySummary {
  month: string;
  totalIncome: number;
  totalExpense: number;
  netResult: number;
  liquidBalance: number;
  currentInvoicesTotal: number;
  divergenceCount: number;
  invoices: InvoiceView[];
  expensesByCategory: CategoryBreakdown[];
  recentTransactions: TransactionView[];
}

export interface MonthlyTrendPoint {
  month: string;
  income: number;
  expense: number;
  net: number;
}

export interface CategorizationRule {
  id: string;
  name: string;
  matchType: RuleMatchType;
  pattern: string;
  categoryId: string;
  priority: number;
  active: boolean;
}

export interface ImportFileView {
  id: string;
  originalFilename: string;
  fileFormat: 'OFX' | 'CSV' | 'PDF';
  sha256Hash: string;
  bankHint: string | null;
  targetAccountId: string | null;
  targetCardId: string | null;
  statementTotal: number | null;
  calculatedTotal: number;
  divergence: number;
  hasDivergence: boolean;
  referenceMonth: string | null;
  encryptedPdf: boolean;
  alreadyImported: boolean;
  warnings: string | null;
}

export interface StagingRowView {
  id: string;
  importFileId: string;
  filename: string;
  accountId: string | null;
  cardId: string | null;
  transactionDate: string;
  competenceDate: string;
  cashDate: string;
  amount: number;
  description: string;
  fitId: string | null;
  suggestedType: TransactionType;
  suggestedCategoryId: string | null;
  suggestedCategoryName: string | null;
  matchedRuleId: string | null;
  installmentNumber: number | null;
  installmentTotal: number | null;
  duplicate: boolean;
  duplicateReason: string | null;
  matchedCounterpartStagingId: string | null;
  action: StagingAction;
}

export interface BatchDetailView {
  id: string;
  status: BatchStatus;
  totalRows: number;
  newRows: number;
  duplicateRows: number;
  uncategorizedRows: number;
  summary: string | null;
  createdAt: string;
  confirmedAt: string | null;
  revertedAt: string | null;
  files: ImportFileView[];
  rows: StagingRowView[];
}

export interface BatchSummaryView {
  id: string;
  status: BatchStatus;
  totalRows: number;
  newRows: number;
  duplicateRows: number;
  summary: string | null;
  createdAt: string;
  confirmedAt: string | null;
  revertedAt: string | null;
  filenames: string[];
}
