-- Optimistic-lock guard for wallet balances
ALTER TABLE wallets ADD COLUMN version BIGINT DEFAULT 0 NOT NULL;

-- Internal accounts that can never log in, and per-user token revocation
ALTER TABLE users ADD COLUMN system_account BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE users ADD COLUMN token_version INTEGER DEFAULT 0 NOT NULL;

-- Mark only the treasury the application itself created (recognised by its built-in placeholder hash).
-- If someone registered this address with their own password, the row stays unmarked and the
-- application refuses treasury operations until an operator investigates.
UPDATE users
SET system_account = TRUE, password_hash = '!disabled'
WHERE email = 'demo.faucet@system.local'
  AND password_hash = '$2a$10$e8w.YwGq4vLw1c3Z.Dymkeo2R1nQ7Vp4qGk0GfV/x9vW5hYmX9fO2';
