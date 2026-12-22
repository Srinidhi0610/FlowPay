-- ===================================================================
-- V5 (PostgreSQL): DB-level Ledger Immutability & Lifecycle Constraints
-- ===================================================================

-- 1. Enforce valid transfer status and type values
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_transfers_status'
    ) THEN
        ALTER TABLE transfers
            ADD CONSTRAINT chk_transfers_status
            CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED', 'CANCELLED', 'FLAGGED', 'REVERSED'));
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_transfers_type'
    ) THEN
        ALTER TABLE transfers
            ADD CONSTRAINT chk_transfers_type
            CHECK (transfer_type IN ('P2P', 'DEPOSIT', 'REVERSAL', 'ADJUSTMENT'));
    END IF;
END $$;

-- 2. Prevent UPDATE and DELETE on ledger_entries at the database level
CREATE OR REPLACE FUNCTION prevent_ledger_entry_modification()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'ledger_entries records are immutable and cannot be modified or deleted';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_ledger_entries_no_update ON ledger_entries;
CREATE TRIGGER trg_ledger_entries_no_update
    BEFORE UPDATE ON ledger_entries
    FOR EACH ROW
    EXECUTE FUNCTION prevent_ledger_entry_modification();

DROP TRIGGER IF EXISTS trg_ledger_entries_no_delete ON ledger_entries;
CREATE TRIGGER trg_ledger_entries_no_delete
    BEFORE DELETE ON ledger_entries
    FOR EACH ROW
    EXECUTE FUNCTION prevent_ledger_entry_modification();

-- 3. Prevent UPDATE and DELETE on transfer_status_history
CREATE OR REPLACE FUNCTION prevent_transfer_history_modification()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'transfer_status_history records are immutable and cannot be modified or deleted';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_transfer_history_no_update ON transfer_status_history;
CREATE TRIGGER trg_transfer_history_no_update
    BEFORE UPDATE ON transfer_status_history
    FOR EACH ROW
    EXECUTE FUNCTION prevent_transfer_history_modification();

DROP TRIGGER IF EXISTS trg_transfer_history_no_delete ON transfer_status_history;
CREATE TRIGGER trg_transfer_history_no_delete
    BEFORE DELETE ON transfer_status_history
    FOR EACH ROW
    EXECUTE FUNCTION prevent_transfer_history_modification();
