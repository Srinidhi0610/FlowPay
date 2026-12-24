package com.wallet.repository;

import com.wallet.entity.Transfer;
import com.wallet.entity.TransferStatus;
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
import java.util.Optional;

@Repository
public interface TransferRepository extends JpaRepository<Transfer, Long> {

    List<Transfer> findBySenderWalletIdOrRecipientWalletId(Long senderWalletId, Long recipientWalletId);

    List<Transfer> findBySenderWalletOwnerIdOrRecipientWalletOwnerId(Long senderOwnerId, Long recipientOwnerId);

    List<Transfer> findByStatus(TransferStatus status);

    /**
     * Finds a transfer by the sender wallet ID and client idempotency key.
     * Matches the composite unique constraint uk_transfers_sender_idempotency (sender_wallet_id, idempotency_key).
     *
     * @param senderWalletId ID of the sender's wallet
     * @param idempotencyKey unique request token scoped to the sender wallet
     * @return an {@link Optional} containing the transfer if one already exists, or empty otherwise
     */
    Optional<Transfer> findBySenderWalletIdAndIdempotencyKey(Long senderWalletId, String idempotencyKey);

    /**
     * Retrieves a paginated list of transfers where the specified user is the owner
     * of either the sender wallet or the recipient wallet.
     *
     * @param userId ID of the user
     * @param pageable pagination and sorting parameters
     * @return page of transfers involving the user
     */
    @Query("SELECT t FROM Transfer t WHERE t.senderWallet.owner.id = :userId OR t.recipientWallet.owner.id = :userId")
    Page<Transfer> findByUserId(@Param("userId") Long userId, Pageable pageable);

    boolean existsByReversalOfTransferId(Long originalTransferId);

    Optional<Transfer> findByReversalOfTransferId(Long originalTransferId);

    @Query("""
            SELECT COUNT(t) FROM Transfer t
            WHERE t.senderWallet.id = :senderWalletId
              AND t.transferType = :transferType
              AND t.createdAt >= :since
            """)
    long countRecentBySenderWallet(
            @Param("senderWalletId") Long senderWalletId,
            @Param("transferType") TransferType transferType,
            @Param("since") Instant since);

    @Query("""
            SELECT COUNT(t) FROM Transfer t
            WHERE t.senderWallet.id = :senderWalletId
              AND t.recipientWallet.id = :recipientWalletId
              AND t.transferType = :transferType
              AND t.createdAt >= :since
            """)
    long countRecentBySenderAndRecipient(
            @Param("senderWalletId") Long senderWalletId,
            @Param("recipientWalletId") Long recipientWalletId,
            @Param("transferType") TransferType transferType,
            @Param("since") Instant since);

    @Query("""
            SELECT COALESCE(SUM(t.amount), 0) FROM Transfer t
            WHERE t.senderWallet.id = :senderWalletId
              AND t.transferType = :transferType
              AND t.status IN (com.wallet.entity.TransferStatus.COMPLETED, com.wallet.entity.TransferStatus.FLAGGED)
              AND t.createdAt >= :since
            """)
    BigDecimal sumRecentOutgoingBySenderWallet(
            @Param("senderWalletId") Long senderWalletId,
            @Param("transferType") TransferType transferType,
            @Param("since") Instant since);

    @Query("""
            SELECT COUNT(t) FROM Transfer t
            WHERE t.senderWallet.id = :senderWalletId
              AND t.status = com.wallet.entity.TransferStatus.FAILED
              AND t.createdAt >= :since
            """)
    long countRecentFailedBySenderWallet(
            @Param("senderWalletId") Long senderWalletId,
            @Param("since") Instant since);

    /** Counts transfer attempts from a wallet that were refused and rolled back (kept in the audit log). */
    @org.springframework.data.jpa.repository.Query("""
            SELECT COUNT(a) FROM AuditLog a
            WHERE a.action = com.wallet.entity.AuditAction.TRANSFER_FAILED
              AND a.resourceType = 'WALLET'
              AND a.resourceId = :walletId
              AND a.createdAt >= :since
            """)
    long countRecentRefusedAttempts(
            @org.springframework.data.repository.query.Param("walletId") String walletId,
            @org.springframework.data.repository.query.Param("since") java.time.Instant since);
}
