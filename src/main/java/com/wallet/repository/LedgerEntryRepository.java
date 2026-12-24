package com.wallet.repository;

import com.wallet.entity.LedgerEntry;
import com.wallet.entity.LedgerEntryType;
import com.wallet.entity.TransferType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Repository
public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    List<LedgerEntry> findByTransferId(Long transferId);

    List<LedgerEntry> findByTransferIdOrderByIdAsc(Long transferId);

    List<LedgerEntry> findByWalletId(Long walletId);

    List<LedgerEntry> findByWalletIdOrderByCreatedAtDesc(Long walletId);

    @Query("""
            SELECT l FROM LedgerEntry l
            WHERE l.wallet.id = :walletId
              AND (:transferType IS NULL OR l.transfer.transferType = :transferType)
              AND (:entryType IS NULL OR l.entryType = :entryType)
              AND (cast(:fromTime as Instant) IS NULL OR l.createdAt >= :fromTime)
              AND (cast(:toTime as Instant) IS NULL OR l.createdAt <= :toTime)
            """)
    Page<LedgerEntry> searchByWallet(
            @Param("walletId") Long walletId,
            @Param("transferType") TransferType transferType,
            @Param("entryType") LedgerEntryType entryType,
            @Param("fromTime") Instant fromTime,
            @Param("toTime") Instant toTime,
            Pageable pageable);

    @Query("""
            SELECT COALESCE(SUM(
                CASE WHEN l.entryType = com.wallet.entity.LedgerEntryType.CREDIT
                     THEN l.amount
                     ELSE -l.amount
                END
            ), 0)
            FROM LedgerEntry l
            WHERE l.wallet.id = :walletId
            """)
    BigDecimal calculateWalletLedgerBalance(@Param("walletId") Long walletId);

    @Query("""
            SELECT COALESCE(SUM(l.amount), 0)
            FROM LedgerEntry l
            WHERE l.transfer.id = :transferId
              AND l.entryType = :entryType
            """)
    BigDecimal sumByTransferIdAndEntryType(
            @Param("transferId") Long transferId,
            @Param("entryType") LedgerEntryType entryType);
}
