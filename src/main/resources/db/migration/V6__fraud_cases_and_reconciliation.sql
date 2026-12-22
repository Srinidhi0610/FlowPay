-- ===================================================================
-- V6: Fraud Detection Cases & Automated Financial Reconciliation
-- Portable across PostgreSQL 14+ and H2 (PostgreSQL mode)
-- ===================================================================

-- 1. Fraud Cases Table
CREATE TABLE IF NOT EXISTS fraud_cases (
    id BIGSERIAL PRIMARY KEY,
    transfer_id BIGINT NOT NULL,
    risk_score INT NOT NULL,
    risk_level VARCHAR(20) NOT NULL,
    triggered_rules TEXT NOT NULL,
    explanation VARCHAR(1000) NOT NULL,
    review_status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    reviewer_id BIGINT NULL,
    reviewed_at TIMESTAMP WITH TIME ZONE NULL,
    review_decision VARCHAR(20) NULL,
    review_reason VARCHAR(500) NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NULL,
    CONSTRAINT uk_fraud_cases_transfer UNIQUE (transfer_id),
    CONSTRAINT fk_fraud_cases_transfer FOREIGN KEY (transfer_id) REFERENCES transfers(id) ON DELETE RESTRICT,
    CONSTRAINT chk_fraud_cases_score_non_negative CHECK (risk_score >= 0)
);

CREATE INDEX IF NOT EXISTS idx_fraud_cases_risk_level ON fraud_cases(risk_level);
CREATE INDEX IF NOT EXISTS idx_fraud_cases_review_status ON fraud_cases(review_status);
CREATE INDEX IF NOT EXISTS idx_fraud_cases_created_at ON fraud_cases(created_at);

-- 2. Reconciliation Runs Table
CREATE TABLE IF NOT EXISTS reconciliation_runs (
    id BIGSERIAL PRIMARY KEY,
    reconciliation_type VARCHAR(30) NOT NULL,
    execution_status VARCHAR(20) NOT NULL,
    triggered_by_user_id BIGINT NULL,
    total_records_checked INT NOT NULL DEFAULT 0,
    discrepancy_count INT NOT NULL DEFAULT 0,
    total_debits NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    total_credits NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    total_wallet_balances NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    total_ledger_balances NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    summary VARCHAR(1000) NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP WITH TIME ZONE NULL
);

CREATE INDEX IF NOT EXISTS idx_recon_runs_started_at ON reconciliation_runs(started_at);
CREATE INDEX IF NOT EXISTS idx_recon_runs_status ON reconciliation_runs(execution_status);

-- 3. Reconciliation Discrepancies Table
CREATE TABLE IF NOT EXISTS reconciliation_discrepancies (
    id BIGSERIAL PRIMARY KEY,
    reconciliation_run_id BIGINT NOT NULL,
    discrepancy_type VARCHAR(50) NOT NULL,
    severity VARCHAR(20) NOT NULL,
    resource_type VARCHAR(40) NOT NULL,
    resource_id BIGINT NULL,
    expected_amount NUMERIC(19, 4) NULL,
    actual_amount NUMERIC(19, 4) NULL,
    difference_amount NUMERIC(19, 4) NULL,
    description VARCHAR(1000) NOT NULL,
    resolution_status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    resolved_by_user_id BIGINT NULL,
    resolution_note VARCHAR(500) NULL,
    resolved_at TIMESTAMP WITH TIME ZONE NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_recon_disc_run FOREIGN KEY (reconciliation_run_id) REFERENCES reconciliation_runs(id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_recon_disc_run_id ON reconciliation_discrepancies(reconciliation_run_id);
CREATE INDEX IF NOT EXISTS idx_recon_disc_severity ON reconciliation_discrepancies(severity);
CREATE INDEX IF NOT EXISTS idx_recon_disc_resolution ON reconciliation_discrepancies(resolution_status);
