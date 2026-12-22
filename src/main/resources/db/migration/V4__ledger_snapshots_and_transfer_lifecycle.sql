-- ===================================================================
-- V4: Ledger Balance Snapshots & Transfer Lifecycle Enhancements
-- Portable across PostgreSQL 14+ and H2 (PostgreSQL mode)
-- ===================================================================

-- 1. Extend transfers with lifecycle, type, reversal link, and optimistic locking
ALTER TABLE transfers
    ADD COLUMN IF NOT EXISTS transfer_type VARCHAR(20) NOT NULL DEFAULT 'P2P';

ALTER TABLE transfers
    ADD COLUMN IF NOT EXISTS reversal_of_transfer_id BIGINT NULL;

ALTER TABLE transfers
    ADD COLUMN IF NOT EXISTS description VARCHAR(255) NULL;

ALTER TABLE transfers
    ADD COLUMN IF NOT EXISTS failure_reason VARCHAR(500) NULL;

ALTER TABLE transfers
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE NULL;

ALTER TABLE transfers
    ADD COLUMN IF NOT EXISTS completed_at TIMESTAMP WITH TIME ZONE NULL;

ALTER TABLE transfers
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

-- Backfill completed_at for existing completed transfers
UPDATE transfers
SET completed_at = created_at
WHERE status = 'COMPLETED' AND completed_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_transfers_type ON transfers(transfer_type);
CREATE INDEX IF NOT EXISTS idx_transfers_reversal_of ON transfers(reversal_of_transfer_id);

-- Enforce unique reversal per original transfer
ALTER TABLE transfers
    ADD CONSTRAINT uk_transfers_reversal_of UNIQUE (reversal_of_transfer_id);

ALTER TABLE transfers
    ADD CONSTRAINT fk_transfers_reversal_of
    FOREIGN KEY (reversal_of_transfer_id) REFERENCES transfers(id) ON DELETE RESTRICT;

-- 2. Add balance_after snapshot to ledger_entries for authoritative point-in-time auditing
ALTER TABLE ledger_entries
    ADD COLUMN IF NOT EXISTS balance_after NUMERIC(19, 4) NULL;

CREATE INDEX IF NOT EXISTS idx_ledger_wallet_created_id
    ON ledger_entries(wallet_id, created_at, id);

-- 3. Immutable transfer lifecycle status history table
CREATE TABLE IF NOT EXISTS transfer_status_history (
    id BIGSERIAL PRIMARY KEY,
    transfer_id BIGINT NOT NULL,
    from_status VARCHAR(20) NULL,
    to_status VARCHAR(20) NOT NULL,
    reason VARCHAR(500) NULL,
    changed_by_user_id BIGINT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_transfer_history_transfer
        FOREIGN KEY (transfer_id) REFERENCES transfers(id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_transfer_history_transfer_id
    ON transfer_status_history(transfer_id);
