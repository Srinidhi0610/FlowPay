-- ===================================================================
-- V2: Add RBAC Roles to Users and Immutable Audit Logs Table
-- Safe for existing databases: existing users receive CUSTOMER role.
-- Portable across PostgreSQL 14+ and H2 (PostgreSQL mode).
-- ===================================================================

-- 1. Add role column to users with safe default for existing rows
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS role VARCHAR(30) NOT NULL DEFAULT 'CUSTOMER';

CREATE INDEX IF NOT EXISTS idx_users_role ON users(role);

-- 2. Immutable Audit Logs Table
CREATE TABLE IF NOT EXISTS audit_logs (
    id BIGSERIAL PRIMARY KEY,
    actor_user_id BIGINT NULL,
    action VARCHAR(64) NOT NULL,
    resource_type VARCHAR(64) NOT NULL,
    resource_id VARCHAR(100) NULL,
    correlation_id VARCHAR(64) NULL,
    ip_address VARCHAR(64) NULL,
    outcome VARCHAR(20) NOT NULL DEFAULT 'SUCCESS',
    before_state TEXT NULL,
    after_state TEXT NULL,
    details VARCHAR(500) NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_audit_logs_actor_user_id ON audit_logs(actor_user_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_action ON audit_logs(action);
CREATE INDEX IF NOT EXISTS idx_audit_logs_resource ON audit_logs(resource_type, resource_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_correlation_id ON audit_logs(correlation_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_created_at ON audit_logs(created_at);
