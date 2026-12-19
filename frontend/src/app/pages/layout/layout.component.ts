import { Component, inject } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../../core/auth.service';

@Component({
  selector: 'app-layout',
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  template: `
    <div class="shell">
      <aside class="sidebar">
        <div class="sidebar-brand">
          <div class="brand-mark">R$</div>
          <div>
            <div class="brand-title">Finanças</div>
            <div class="brand-sub">Uso pessoal</div>
          </div>
        </div>

        <nav class="nav">
          <a routerLink="/" routerLinkActive="active" [routerLinkActiveOptions]="{ exact: true }">
            <span class="dot"></span> Visão do Mês
          </a>
          <a routerLink="/importar" routerLinkActive="active">
            <span class="dot"></span> Importar Arquivos
          </a>
          <a routerLink="/lancamentos" routerLinkActive="active">
            <span class="dot"></span> Lançamentos
          </a>
          <a routerLink="/contas" routerLinkActive="active">
            <span class="dot"></span> Contas e Cartões
          </a>
          <a routerLink="/categorias" routerLinkActive="active">
            <span class="dot"></span> Categorias e Regras
          </a>
        </nav>

        <div class="sidebar-footer">
          <div class="user-info">
            <div class="user-name">{{ auth.user()?.name || 'Minha Conta' }}</div>
            <div class="user-email">{{ auth.user()?.email }}</div>
          </div>
          <button class="btn btn-ghost btn-sm" (click)="logout()">Sair</button>
        </div>
      </aside>

      <main class="content">
        <div class="content-inner">
          <router-outlet />
        </div>
      </main>
    </div>
  `,
  styles: [`
    .shell {
      min-height: 100vh;
      display: grid;
      grid-template-columns: 248px 1fr;
    }
    .sidebar {
      background: #fff;
      border-right: 1px solid var(--border);
      padding: 20px 14px;
      display: flex;
      flex-direction: column;
      gap: 24px;
      position: sticky;
      top: 0;
      height: 100vh;
    }
    .sidebar-brand {
      display: flex;
      align-items: center;
      gap: 11px;
      padding: 4px 8px;
    }
    .brand-mark {
      width: 38px;
      height: 38px;
      border-radius: 11px;
      background: var(--primary);
      color: #fff;
      font-weight: 700;
      font-size: 14px;
      display: flex;
      align-items: center;
      justify-content: center;
    }
    .brand-title { font-weight: 700; font-size: 15px; line-height: 1.2; }
    .brand-sub { font-size: 12px; color: var(--text-soft); }

    .nav {
      display: flex;
      flex-direction: column;
      gap: 4px;
      flex: 1;
    }
    .nav a {
      display: flex;
      align-items: center;
      gap: 10px;
      padding: 10px 12px;
      border-radius: 10px;
      font-weight: 500;
      color: var(--text-muted);
      transition: background 0.15s ease, color 0.15s ease;
    }
    .nav a:hover {
      background: var(--surface-muted);
      color: var(--text);
    }
    .nav a.active {
      background: var(--primary-soft);
      color: var(--primary);
      font-weight: 600;
    }
    .dot {
      width: 7px;
      height: 7px;
      border-radius: 50%;
      background: currentColor;
      opacity: 0.55;
    }
    .nav a.active .dot { opacity: 1; }

    .sidebar-footer {
      border-top: 1px solid var(--border);
      padding: 14px 8px 4px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
    }
    .user-info { min-width: 0; }
    .user-name { font-size: 13px; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .user-email { font-size: 11px; color: var(--text-soft); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

    .content {
      padding: 28px 32px;
      overflow-x: hidden;
    }
    .content-inner {
      max-width: 1180px;
      margin: 0 auto;
    }

    @media (max-width: 900px) {
      .shell { grid-template-columns: 1fr; }
      .sidebar {
        position: static;
        height: auto;
        border-right: none;
        border-bottom: 1px solid var(--border);
      }
      .nav { flex-direction: row; flex-wrap: wrap; }
      .content { padding: 18px 14px; }
    }
  `]
})
export class LayoutComponent {
  readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  logout(): void {
    this.auth.logout().subscribe(() => this.router.navigate(['/login']));
  }
}
