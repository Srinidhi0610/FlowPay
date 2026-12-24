-- Row-level triggers do not fire for TRUNCATE, so block it with statement-level triggers.
CREATE OR REPLACE FUNCTION prevent_immutable_truncate()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION '% records are immutable and cannot be truncated', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_entries_no_truncate BEFORE TRUNCATE ON ledger_entries
    FOR EACH STATEMENT EXECUTE FUNCTION prevent_immutable_truncate();
CREATE TRIGGER trg_transfer_history_no_truncate BEFORE TRUNCATE ON transfer_status_history
    FOR EACH STATEMENT EXECUTE FUNCTION prevent_immutable_truncate();
CREATE TRIGGER trg_audit_logs_no_truncate BEFORE TRUNCATE ON audit_logs
    FOR EACH STATEMENT EXECUTE FUNCTION prevent_immutable_truncate();
