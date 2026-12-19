# Finanças Pessoais — Monólito Modular (Fase 1 MVP)

Aplicação web pessoal (single-user) para controle completo de finanças: contas correntes, cartões de crédito (faturas e parcelamentos mensais), receitas/despesas/transferências, orçamento por categoria e **importação manual em lote de arquivos bancários (OFX, CSV e PDF com senha opcional)** — sem integração bancária automática e sem armazenar arquivos brutos no servidor.

## Bancos suportados (Strategy Pattern)
- **Caixa Econômica Federal:** OFX, CSV (`;` / `,`, `D`/`C`, metadados ignorados) e PDF (com senha opcional)
- **Nubank:** OFX, CSV de conta (`Data,Valor,Identificador,Descrição`), CSV de fatura (`date,title,amount`) e PDF (com senha opcional)

> **Hierarquia recomendada:** OFX (extrato de conta) → CSV (fatura de cartão) → PDF (último recurso).

---

## Estrutura do Projeto
```text
personal-finance/
├── backend/              # Java 21 + Spring Boot 3.4 + Flyway + PDFBox + Commons CSV
│   └── src/main/java/com/personalfinance/
│       ├── auth/         # Login único (sem cadastro), BCrypt, HttpOnly JWT, rate limit
│       ├── ledger/       # Contas, categorias, lançamentos imutáveis, parcelas
│       ├── cards/        # Cartões, ciclo fechamento/vencimento, faturas (calculado vs oficial)
│       ├── imports/      # ImportBatch, staging, parsers OFX/CSV/PDF, dedup, regras, matching
│       └── reporting/    # Resumo mensal, orçamento por categoria e série de 6 meses
├── frontend/             # Angular 19 (standalone + signals) + Chart.js (pt-BR)
├── docker-compose.yml    # PostgreSQL 16 + Backend + Frontend/Nginx
├── render.yaml           # Blueprint gratuito para deploy do backend no Render
└── .env.example          # Modelo de variáveis de ambiente (nunca commite .env real)
```

---

## 1. Rodar localmente (sem precisar de Docker)

Você já tem o **perfil `local`** (banco em arquivo compatível com PostgreSQL + Flyway) pronto para testar imediatamente.

### Backend
```powershell
cd backend
mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```
Credenciais padrão **apenas do perfil local**: `admin@local.test` / `Financas@2026!` (altere com `APP_ADMIN_EMAIL` e `APP_ADMIN_PASSWORD` se quiser).

### Frontend (em outro terminal)
```powershell
cd frontend
npm install
npm start
```
Acesse: `http://localhost:4200`

### Rodar os testes unitários e de integração (backend)
```powershell
cd backend
mvn test
```

---

## 2. Rodar com Docker Compose (PostgreSQL real)
```powershell
copy .env.example .env
# Edite o .env com uma senha forte e APP_JWT_SECRET (>= 32 caracteres)
docker compose up --build
```
Acesse: `http://localhost:4200`

---

## 3. Publicar na web de graça (Opção A)

1. **Banco PostgreSQL grátis — [Neon](https://neon.tech):**
   - Crie um projeto e copie a JDBC URL (`jdbc:postgresql://...`), usuário e senha.
2. **Backend grátis — [Render](https://render.com):**
   - Conecte seu repositório Git e use o `render.yaml` (ou crie um *Web Service* Docker apontando para `backend/`).
   - Preencha as variáveis de ambiente:
     - `SPRING_PROFILES_ACTIVE=prod`
     - `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` (do Neon)
     - `APP_ADMIN_EMAIL`, `APP_ADMIN_PASSWORD` (sua senha forte única!)
     - `APP_JWT_SECRET` (gerado automaticamente pelo Render)
     - `APP_COOKIE_SECURE=true`
     - `APP_ALLOWED_ORIGINS=https://SEU-APP.pages.dev`
3. **Frontend grátis — [Cloudflare Pages](https://pages.cloudflare.com):**
   - Atualize `apiUrl` em `frontend/src/environments/environment.prod.ts` para `https://SEU-BACKEND.onrender.com/api`.
   - Configure o build:
     - Root directory: `frontend`
     - Build command: `npm run build`
     - Output directory: `dist/personal-finance/browser`
4. **Dica extra de segurança (grátis):**
   - Ative o **Cloudflare Access** na frente do domínio do Cloudflare Pages — ninguém nem enxerga a tela de login antes de validar seu e-mail.

---

## Segurança e Privacidade (Resumo)
- Sem tela de cadastro: apenas 1 usuário criado via variáveis de ambiente / banco (hash BCrypt).
- Rate limit no `/api/auth/login` contra força bruta.
- Cookie `HttpOnly` + `Secure` + `SameSite` (nenhum token salvo em `localStorage`).
- **Nenhum arquivo PDF/CSV/OFX bruto nem senha de PDF é salvo no servidor ou banco** — tudo é processado em memória e descartado.
- Lançamentos confirmados são **imutáveis**: correções geram estornos (`REVERSAL`), preservando o histórico completo.
