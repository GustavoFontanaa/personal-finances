-- V1__init.sql
-- Core schema for Personal Finance Modular Monolith (Phase 1 MVP)
-- Strict precision: NUMERIC(19,2) for currency, NUMERIC(19,6) for quantities/rates. No float/double.

CREATE TABLE app_users (
    id              UUID PRIMARY KEY,
    email           VARCHAR(255) NOT NULL UNIQUE,
    display_name    VARCHAR(120) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL
);

-- Ledger accounts: real user accounts, credit card liabilities, investment accounts, and internal system accounts
CREATE TABLE accounts (
    id              UUID PRIMARY KEY,
    name            VARCHAR(120) NOT NULL,
    account_type    VARCHAR(30) NOT NULL, -- CHECKING, WALLET, SAVINGS, INVESTMENT, CREDIT_CARD, INCOME, EXPENSE
    institution     VARCHAR(40) NOT NULL, -- NUBANK, CAIXA, OTHER, SYSTEM
    initial_balance NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
    is_system       BOOLEAN NOT NULL DEFAULT FALSE,
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    color           VARCHAR(20) NOT NULL DEFAULT '#3B82F6',
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE categories (
    id              UUID PRIMARY KEY,
    name            VARCHAR(80) NOT NULL,
    kind            VARCHAR(20) NOT NULL, -- INCOME, EXPENSE
    color           VARCHAR(20) NOT NULL DEFAULT '#64748B',
    icon            VARCHAR(40) NOT NULL DEFAULT 'tag',
    monthly_budget  NUMERIC(19, 2),
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_categories_name_kind UNIQUE (name, kind)
);

CREATE TABLE credit_cards (
    id              UUID PRIMARY KEY,
    account_id      UUID NOT NULL UNIQUE REFERENCES accounts(id),
    name            VARCHAR(120) NOT NULL,
    issuer          VARCHAR(40) NOT NULL, -- NUBANK, CAIXA, OTHER
    last_four       VARCHAR(4),
    closing_day     INTEGER NOT NULL,
    due_day         INTEGER NOT NULL,
    credit_limit    NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
    color           VARCHAR(20) NOT NULL DEFAULT '#8B5CF6',
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_closing_day CHECK (closing_day BETWEEN 1 AND 31),
    CONSTRAINT chk_due_day CHECK (due_day BETWEEN 1 AND 31)
);

CREATE TABLE card_invoices (
    id                  UUID PRIMARY KEY,
    card_id             UUID NOT NULL REFERENCES credit_cards(id),
    reference_month     VARCHAR(7) NOT NULL, -- YYYY-MM
    closing_date        DATE NOT NULL,
    due_date            DATE NOT NULL,
    calculated_total    NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
    consolidated_total  NUMERIC(19, 2),
    status              VARCHAR(20) NOT NULL DEFAULT 'OPEN', -- OPEN, CLOSED, PAID
    notes               TEXT,
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_card_invoice_month UNIQUE (card_id, reference_month)
);

CREATE TABLE installment_groups (
    id                      UUID PRIMARY KEY,
    card_id                 UUID REFERENCES credit_cards(id),
    account_id              UUID NOT NULL REFERENCES accounts(id),
    category_id             UUID REFERENCES categories(id),
    description             VARCHAR(255) NOT NULL,
    total_amount            NUMERIC(19, 2) NOT NULL,
    installment_count       INTEGER NOT NULL,
    first_competence_month  VARCHAR(7) NOT NULL, -- YYYY-MM
    created_at              TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_installment_count CHECK (installment_count >= 2)
);

CREATE TABLE import_batches (
    id              UUID PRIMARY KEY,
    status          VARCHAR(20) NOT NULL, -- STAGING, CONFIRMED, REVERTED, FAILED
    total_rows      INTEGER NOT NULL DEFAULT 0,
    new_rows        INTEGER NOT NULL DEFAULT 0,
    duplicate_rows  INTEGER NOT NULL DEFAULT 0,
    summary         TEXT,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    confirmed_at    TIMESTAMP WITH TIME ZONE,
    reverted_at     TIMESTAMP WITH TIME ZONE
);

CREATE TABLE import_files (
    id                  UUID PRIMARY KEY,
    batch_id            UUID NOT NULL REFERENCES import_batches(id),
    original_filename   VARCHAR(255) NOT NULL,
    file_format         VARCHAR(10) NOT NULL, -- OFX, CSV, PDF
    sha256_hash         VARCHAR(64) NOT NULL,
    bank_hint           VARCHAR(40),
    target_account_id   UUID REFERENCES accounts(id),
    target_card_id      UUID REFERENCES credit_cards(id),
    statement_total     NUMERIC(19, 2),
    reference_month     VARCHAR(7),
    encrypted_pdf       BOOLEAN NOT NULL DEFAULT FALSE,
    already_imported    BOOLEAN NOT NULL DEFAULT FALSE,
    warnings            TEXT,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_import_files_sha256 ON import_files(sha256_hash);

-- Immutable ledger transactions (simplified double-entry)
CREATE TABLE ledger_transactions (
    id                      UUID PRIMARY KEY,
    source_account_id       UUID NOT NULL REFERENCES accounts(id),
    destination_account_id  UUID NOT NULL REFERENCES accounts(id),
    category_id             UUID REFERENCES categories(id),
    description             VARCHAR(255) NOT NULL,
    normalized_description  VARCHAR(255) NOT NULL,
    amount                  NUMERIC(19, 2) NOT NULL,
    competence_date         DATE NOT NULL,
    cash_date               DATE NOT NULL,
    transaction_type        VARCHAR(30) NOT NULL, -- INCOME, EXPENSE, TRANSFER, CARD_PAYMENT, INVESTMENT_CONTRIBUTION, INVESTMENT_REDEMPTION, REVERSAL
    status                  VARCHAR(20) NOT NULL DEFAULT 'CONFIRMED', -- CONFIRMED, REVERSED
    reverses_transaction_id UUID REFERENCES ledger_transactions(id),
    import_batch_id         UUID REFERENCES import_batches(id),
    card_invoice_id         UUID REFERENCES card_invoices(id),
    installment_group_id    UUID REFERENCES installment_groups(id),
    installment_number      INTEGER,
    installment_total       INTEGER,
    external_fit_id         VARCHAR(128),
    dedup_hash              VARCHAR(64),
    notes                   TEXT,
    created_at              TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_amount_positive CHECK (amount > 0)
);

CREATE INDEX idx_ledger_competence_date ON ledger_transactions(competence_date);
CREATE INDEX idx_ledger_cash_date ON ledger_transactions(cash_date);
CREATE INDEX idx_ledger_source_account ON ledger_transactions(source_account_id);
CREATE INDEX idx_ledger_dest_account ON ledger_transactions(destination_account_id);
CREATE INDEX idx_ledger_import_batch ON ledger_transactions(import_batch_id);
CREATE INDEX idx_ledger_card_invoice ON ledger_transactions(card_invoice_id);
CREATE INDEX idx_ledger_fit_id ON ledger_transactions(external_fit_id);
CREATE INDEX idx_ledger_dedup_hash ON ledger_transactions(dedup_hash);

CREATE TABLE categorization_rules (
    id          UUID PRIMARY KEY,
    name        VARCHAR(120) NOT NULL,
    match_type  VARCHAR(20) NOT NULL, -- CONTAINS, REGEX
    pattern     VARCHAR(255) NOT NULL,
    category_id UUID NOT NULL REFERENCES categories(id),
    priority    INTEGER NOT NULL DEFAULT 100,
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE parsed_transactions (
    id                              UUID PRIMARY KEY,
    batch_id                        UUID NOT NULL REFERENCES import_batches(id),
    import_file_id                  UUID NOT NULL REFERENCES import_files(id),
    account_id                      UUID REFERENCES accounts(id),
    card_id                         UUID REFERENCES credit_cards(id),
    transaction_date                DATE NOT NULL,
    competence_date                 DATE NOT NULL,
    cash_date                       DATE NOT NULL,
    amount                          NUMERIC(19, 2) NOT NULL, -- signed: negative = outflow/expense, positive = inflow/income
    description                     VARCHAR(255) NOT NULL,
    normalized_description          VARCHAR(255) NOT NULL,
    fit_id                          VARCHAR(128),
    dedup_hash                      VARCHAR(64) NOT NULL,
    suggested_type                  VARCHAR(30) NOT NULL, -- INCOME, EXPENSE, TRANSFER, CARD_PAYMENT
    suggested_category_id           UUID REFERENCES categories(id),
    matched_rule_id                 UUID REFERENCES categorization_rules(id),
    installment_number              INTEGER,
    installment_total               INTEGER,
    is_duplicate                    BOOLEAN NOT NULL DEFAULT FALSE,
    duplicate_reason                VARCHAR(120),
    matched_counterpart_staging_id  UUID,
    action                          VARCHAR(20) NOT NULL DEFAULT 'IMPORT', -- IMPORT, SKIP
    created_at                      TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_parsed_tx_batch ON parsed_transactions(batch_id);
