import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import {
  AccountType, AccountView, BatchDetailView, BatchSummaryView, CardView,
  CategorizationRule, Category, CategoryKind, ImportFileView, Institution,
  InvoiceStatus, InvoiceView, MonthlySummary, MonthlyTrendPoint,
  RuleMatchType, StagingAction, StagingRowView, TransactionType, TransactionView
} from './models';

export interface UploadMetaItem {
  targetAccountId: string | null;
  targetCardId: string | null;
  bankHint: string | null;
  pdfPassword: string | null;
}

@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);
  private readonly base = environment.apiUrl;

  // Reporting
  getMonthlySummary(month: string): Observable<MonthlySummary> {
    return this.http.get<MonthlySummary>(`${this.base}/reports/monthly`, { params: { month } });
  }

  getTrend(months = 6, endMonth?: string): Observable<MonthlyTrendPoint[]> {
    let params = new HttpParams().set('months', months);
    if (endMonth) params = params.set('endMonth', endMonth);
    return this.http.get<MonthlyTrendPoint[]>(`${this.base}/reports/trend`, { params });
  }

  // Accounts
  listAccounts(): Observable<AccountView[]> {
    return this.http.get<AccountView[]>(`${this.base}/accounts`);
  }

  createAccount(body: {
    name: string; accountType: AccountType; institution: Institution;
    initialBalance: number; color: string;
  }): Observable<AccountView> {
    return this.http.post<AccountView>(`${this.base}/accounts`, body);
  }

  updateAccount(id: string, body: Partial<{
    name: string; institution: Institution; initialBalance: number; color: string; active: boolean;
  }>): Observable<AccountView> {
    return this.http.put<AccountView>(`${this.base}/accounts/${id}`, body);
  }

  // Cards & Invoices
  listCards(): Observable<CardView[]> {
    return this.http.get<CardView[]>(`${this.base}/cards`);
  }

  createCard(body: {
    name: string; issuer: Institution; lastFour?: string; closingDay: number;
    dueDay: number; creditLimit: number; color: string;
  }): Observable<CardView> {
    return this.http.post<CardView>(`${this.base}/cards`, body);
  }

  listInvoices(cardId: string): Observable<InvoiceView[]> {
    return this.http.get<InvoiceView[]>(`${this.base}/cards/${cardId}/invoices`);
  }

  consolidateInvoice(invoiceId: string, body: {
    consolidatedTotal: number | null; status?: InvoiceStatus; notes?: string;
  }): Observable<InvoiceView> {
    return this.http.patch<InvoiceView>(`${this.base}/cards/invoices/${invoiceId}`, body);
  }

  // Categories
  listCategories(): Observable<Category[]> {
    return this.http.get<Category[]>(`${this.base}/categories`);
  }

  createCategory(body: {
    name: string; kind: CategoryKind; color: string; icon?: string; monthlyBudget?: number | null;
  }): Observable<Category> {
    return this.http.post<Category>(`${this.base}/categories`, body);
  }

  updateCategory(id: string, body: Partial<{
    name: string; color: string; icon: string; monthlyBudget: number | null; active: boolean;
  }>): Observable<Category> {
    return this.http.put<Category>(`${this.base}/categories/${id}`, body);
  }

  // Rules
  listRules(): Observable<CategorizationRule[]> {
    return this.http.get<CategorizationRule[]>(`${this.base}/rules`);
  }

  createRule(body: {
    name: string; matchType: RuleMatchType; pattern: string; categoryId: string; priority?: number;
  }): Observable<CategorizationRule> {
    return this.http.post<CategorizationRule>(`${this.base}/rules`, body);
  }

  deleteRule(id: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/rules/${id}`);
  }

  // Transactions
  listTransactions(filters: {
    month: string; accountId?: string; categoryId?: string; type?: TransactionType;
  }): Observable<TransactionView[]> {
    let params = new HttpParams().set('month', filters.month);
    if (filters.accountId) params = params.set('accountId', filters.accountId);
    if (filters.categoryId) params = params.set('categoryId', filters.categoryId);
    if (filters.type) params = params.set('type', filters.type);
    return this.http.get<TransactionView[]>(`${this.base}/transactions`, { params });
  }

  createTransaction(body: {
    transactionType: TransactionType;
    sourceAccountId?: string | null;
    destinationAccountId?: string | null;
    categoryId?: string | null;
    description: string;
    amount: number;
    competenceDate: string;
    cashDate?: string;
    installmentCount?: number | null;
    notes?: string;
  }): Observable<TransactionView[]> {
    return this.http.post<TransactionView[]>(`${this.base}/transactions`, body);
  }

  reverseTransaction(id: string, reason?: string): Observable<TransactionView> {
    return this.http.post<TransactionView>(`${this.base}/transactions/${id}/reverse`, { reason });
  }

  // Imports
  uploadBatch(files: File[], metas: UploadMetaItem[]): Observable<BatchDetailView> {
    const fd = new FormData();
    files.forEach(f => fd.append('files', f, f.name));
    fd.append('metadata', JSON.stringify(metas));
    return this.http.post<BatchDetailView>(`${this.base}/imports/batches`, fd);
  }

  listBatches(): Observable<BatchSummaryView[]> {
    return this.http.get<BatchSummaryView[]>(`${this.base}/imports/batches`);
  }

  getBatch(batchId: string): Observable<BatchDetailView> {
    return this.http.get<BatchDetailView>(`${this.base}/imports/batches/${batchId}`);
  }

  updateStagingRow(batchId: string, rowId: string, body: {
    categoryId?: string | null;
    suggestedType?: TransactionType;
    action?: StagingAction;
    createRule?: boolean;
    rulePattern?: string;
    ruleMatchType?: RuleMatchType;
  }): Observable<StagingRowView> {
    return this.http.patch<StagingRowView>(`${this.base}/imports/batches/${batchId}/rows/${rowId}`, body);
  }

  updateFileStatementTotal(batchId: string, fileId: string, statementTotal: number | null): Observable<ImportFileView> {
    return this.http.patch<ImportFileView>(`${this.base}/imports/batches/${batchId}/files/${fileId}`, { statementTotal });
  }

  confirmBatch(batchId: string): Observable<BatchDetailView> {
    return this.http.post<BatchDetailView>(`${this.base}/imports/batches/${batchId}/confirm`, {});
  }

  revertBatch(batchId: string): Observable<BatchDetailView> {
    return this.http.post<BatchDetailView>(`${this.base}/imports/batches/${batchId}/revert`, {});
  }
}
