package com.wallet.repository;

import com.wallet.entity.Wallet;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public class WalletLockRepositoryImpl implements WalletLockRepository {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Wallet> findByIdForUpdate(Long id) {
        Wallet wallet = entityManager.find(Wallet.class, id);
        if (wallet == null) {
            return Optional.empty();
        }
        entityManager.refresh(wallet, LockModeType.PESSIMISTIC_WRITE);
        return Optional.of(wallet);
    }
}
