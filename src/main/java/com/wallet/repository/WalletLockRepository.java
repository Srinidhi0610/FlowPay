package com.wallet.repository;

import com.wallet.entity.Wallet;

import java.util.Optional;

public interface WalletLockRepository {

    /**
     * Locks the wallet row (SELECT ... FOR UPDATE) and always reloads its state from the locked row,
     * even when the wallet was already loaded earlier in the same transaction. A plain JPQL lock query
     * would return the stale first-level-cache copy and could overwrite a newer balance.
     *
     * <p>Must run inside a transaction. Lock two wallets in ascending ID order to prevent deadlocks.</p>
     */
    Optional<Wallet> findByIdForUpdate(Long id);
}
