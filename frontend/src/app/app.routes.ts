import { Routes } from '@angular/router';
import { authGuard } from './core/auth.guard';
import { LoginComponent } from './pages/login/login.component';
import { LayoutComponent } from './pages/layout/layout.component';
import { DashboardComponent } from './pages/dashboard/dashboard.component';
import { ImportsComponent } from './pages/imports/imports.component';
import { TransactionsComponent } from './pages/transactions/transactions.component';
import { AccountsComponent } from './pages/accounts/accounts.component';
import { CategoriesComponent } from './pages/categories/categories.component';

export const routes: Routes = [
  { path: 'login', component: LoginComponent },
  {
    path: '',
    component: LayoutComponent,
    canActivate: [authGuard],
    children: [
      { path: '', component: DashboardComponent },
      { path: 'importar', component: ImportsComponent },
      { path: 'lancamentos', component: TransactionsComponent },
      { path: 'contas', component: AccountsComponent },
      { path: 'categorias', component: CategoriesComponent }
    ]
  },
  { path: '**', redirectTo: '' }
];
