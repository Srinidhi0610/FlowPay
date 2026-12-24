package com.wallet.service;

import com.wallet.dto.AdjustmentRequest;
import com.wallet.dto.ReversalRequest;
import com.wallet.dto.TransferRequest;
import com.wallet.dto.TransferResponse;
import com.wallet.dto.TransferStatusHistoryResponse;
import com.wallet.entity.*;
import com.wallet.exception.*;
import com.wallet.repository.FraudCaseRepository;
import com.wallet.repository.LedgerEntryRepository;
import com.wallet.repository.TransferRepository;
import com.wallet.repository.TransferStatusHistoryRepository;
import com.wallet.repository.UserRepository;
import com.wallet.repository.WalletRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
public class TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);

    private final WalletRepository walletRepository;
    private final TransferRepository transferRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final AuditService auditService;
    private final LedgerService ledgerService;
    private final TransferStatusHistoryRepository statusHistoryRepository;
    private final UserRepository userRepository;
    private final FraudDetectionService fraudDetectionService;
    private final FraudCaseRepository fraudCaseRepository;

    public TransferService(WalletRepository walletRepository,
                           TransferRepository transferRepository,
                           LedgerEntryRepository ledgerEntryRepository) {
        this(walletRepository, transferRepository, ledgerEntryRepository, null, null, null, null, null, null);
    }

    public TransferService(WalletRepository walletRepository,
                           TransferRepository transferRepository,
                           LedgerEntryRepository ledgerEntryRepository,
                           AuditService auditService) {
        this(walletRepository, transferRepository, ledgerEntryRepository, auditService, null, null, null, null, null);
    }

    @Autowired
    public TransferService(WalletRepository walletRepository,
                           TransferRepository transferRepository,
                           LedgerEntryRepository ledgerEntryRepository,
                           @Autowired(required = false) AuditService auditService,
                           @Autowired(required = false) LedgerService ledgerService,
                           @Autowired(required = false) TransferStatusHistoryRepository statusHistoryRepository,
                           @Autowired(required = false) UserRepository userRepository,
                           @Autowired(required = false) FraudDetectionService fraudDetectionService,
                           @Autowired(required = false) FraudCaseRepository fraudCaseRepository) {
        this.walletRepository = walletRepository;
        this.transferRepository = transferRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.auditService = auditService;
        this.ledgerService = ledgerService;
        this.statusHistoryRepository = statusHistoryRepository;
        this.userRepository = userRepository;
        this.fraudDetectionService = fraudDetectionService;
        this.fraudCaseRepository = fraudCaseRepository;
    }

    /**
     * Executes an atomic, double-entry peer-to-peer wallet transfer within a single database transaction,
     * enforcing sender wallet ownership under lock, deterministic lock ordering, and idempotency.
     */
    @Transactional
    public TransferResponse transfer(Long authenticatedUserId, TransferRequest request) {
        validateRequest(request);

        // 1. Initial fast idempotency check
        Optional<Transfer> preLockExisting = transferRepository
                .findBySenderWalletIdAndIdempotencyKey(request.senderWalletId(), request.idempotencyKey());
        if (preLockExisting.isPresent()) {
            Transfer existing = preLockExisting.get();
            if (authenticatedUserId != null && !Objects.equals(existing.getSenderWallet().getOwner().getId(), authenticatedUserId)) {
                throw new UnauthorizedAccessException("You do not have permission to access this transfer");
            }
            return handleExistingTransfer(existing, request);
        }

        // 2. Deterministic pessimistic locking in strictly ascending wallet ID order
        Long senderId = request.senderWalletId();
        Long recipientId = request.recipientWalletId();
        Long firstId = Math.min(senderId, recipientId);
        Long secondId = Math.max(senderId, recipientId);

        Wallet firstWallet = walletRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new WalletNotFoundException("Wallet not found with id: " + firstId));
        Wallet secondWallet = walletRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new WalletNotFoundException("Wallet not found with id: " + secondId));

        Wallet senderWallet = firstWallet.getId().equals(senderId) ? firstWallet : secondWallet;
        Wallet recipientWallet = firstWallet.getId().equals(recipientId) ? firstWallet : secondWallet;

        // Verify sender wallet ownership under lock within the transaction
        if (authenticatedUserId != null && !Objects.equals(senderWallet.getOwner().getId(), authenticatedUserId)) {
            throw new UnauthorizedAccessException("You do not have permission to transfer funds from this wallet");
        }

        // 3. Post-locking idempotency re-check (guards against race conditions while waiting for wallet locks)
        Optional<Transfer> postLockExisting = transferRepository
                .findBySenderWalletIdAndIdempotencyKey(request.senderWalletId(), request.idempotencyKey());
        if (postLockExisting.isPresent()) {
            Transfer existing = postLockExisting.get();
            if (authenticatedUserId != null && !Objects.equals(existing.getSenderWallet().getOwner().getId(), authenticatedUserId)) {
                throw new UnauthorizedAccessException("You do not have permission to access this transfer");
            }
            return handleExistingTransfer(existing, request);
        }

        // 4. Currency consistency validation
        validateCurrencies(request.currency(), senderWallet, recipientWallet);

        // 5. Normalized scale-4 amount and balance validation
        BigDecimal transferAmount = request.amount().setScale(4, RoundingMode.UNNECESSARY);
        if (senderWallet.getBalance().compareTo(transferAmount) < 0) {
            throw new InsufficientBalanceException(String.format(
                    "Insufficient balance in sender wallet id %d: available %s %s, requested %s",
                    senderWallet.getId(), senderWallet.getBalance(), senderWallet.getCurrency(), transferAmount
            ));
        }

        // 6. Fraud evaluation BEFORE any financial postings
        Long actorId = authenticatedUserId != null ? authenticatedUserId : senderWallet.getOwner().getId();
        if (fraudDetectionService != null && fraudCaseRepository != null) {
            FraudEvaluationResult evaluation = fraudDetectionService.evaluate(
                    senderWallet, recipientWallet, transferAmount, null);
            if (evaluation.shouldFlag()) {
                Transfer flaggedTransfer = new Transfer(
                        senderWallet,
                        recipientWallet,
                        transferAmount,
                        senderWallet.getCurrency(),
                        TransferStatus.FLAGGED,
                        request.idempotencyKey()
                );
                flaggedTransfer.setTransferType(TransferType.P2P);
                flaggedTransfer.setDescription("Flagged for compliance review");

                Transfer savedFlagged;
                try {
                    savedFlagged = transferRepository.saveAndFlush(flaggedTransfer);
                } catch (DataIntegrityViolationException ex) {
                    Optional<Transfer> winner = transferRepository
                            .findBySenderWalletIdAndIdempotencyKey(request.senderWalletId(), request.idempotencyKey());
                    if (winner.isPresent()) {
                        return handleExistingTransfer(winner.get(), request);
                    }
                    throw ex;
                }

                String triggeredCsv = String.join(",", evaluation.triggeredRules());
                FraudCase fraudCase = new FraudCase(
                        savedFlagged,
                        evaluation.riskScore(),
                        evaluation.riskLevel(),
                        triggeredCsv,
                        evaluation.explanation()
                );
                FraudCase savedCase = fraudCaseRepository.save(fraudCase);

                recordStatusHistory(savedFlagged, null, TransferStatus.FLAGGED, evaluation.explanation(), actorId);

                if (auditService != null) {
                    auditService.record(
                            actorId,
                            AuditAction.TRANSFER_FLAGGED,
                            "TRANSFER",
                            String.valueOf(savedFlagged.getId()),
                            "FLAGGED",
                            null,
                            Map.of(
                                    "fraudCaseId", savedCase.getId(),
                                    "riskScore", evaluation.riskScore(),
                                    "riskLevel", evaluation.riskLevel().name(),
                                    "triggeredRules", triggeredCsv,
                                    "amount", transferAmount.toPlainString(),
                                    "currency", senderWallet.getCurrency()
                            ),
                            "Transfer flagged for compliance review; no funds moved"
                    );
                }
                log.warn("Transfer flagged transferId={} fraudCaseId={} riskScore={} riskLevel={} rules={}",
                        savedFlagged.getId(), savedCase.getId(), evaluation.riskScore(), evaluation.riskLevel(), triggeredCsv);

                return TransferResponse.fromEntity(savedFlagged);
            }
        }

        // 7. Update balances atomically under lock
        BigDecimal senderBalanceBefore = senderWallet.getBalance();
        BigDecimal recipientBalanceBefore = recipientWallet.getBalance();

        senderWallet.setBalance(senderWallet.getBalance().subtract(transferAmount));
        recipientWallet.setBalance(recipientWallet.getBalance().add(transferAmount));

        walletRepository.save(senderWallet);
        walletRepository.save(recipientWallet);

        // 8. Persist completed Transfer entity
        Transfer transfer = new Transfer(
                senderWallet,
                recipientWallet,
                transferAmount,
                senderWallet.getCurrency(),
                TransferStatus.COMPLETED,
                request.idempotencyKey()
        );
        transfer.setTransferType(TransferType.P2P);

        Transfer savedTransfer;
        try {
            savedTransfer = transferRepository.saveAndFlush(transfer);
        } catch (DataIntegrityViolationException ex) {
            // Simultaneous idempotency race fell through to DB unique constraint
            Optional<Transfer> winner = transferRepository
                    .findBySenderWalletIdAndIdempotencyKey(request.senderWalletId(), request.idempotencyKey());
            if (winner.isPresent()) {
                return handleExistingTransfer(winner.get(), request);
            }
            throw ex;
        }

        // 9. Persist balanced DEBIT and CREDIT ledger entries with balanceAfter snapshots
        postDoubleEntry(savedTransfer, senderWallet, recipientWallet, transferAmount);

        recordStatusHistory(savedTransfer, null, TransferStatus.COMPLETED, "P2P transfer settled", actorId);

        if (auditService != null) {
            auditService.record(
                    actorId,
                    AuditAction.TRANSFER_COMPLETED,
                    "TRANSFER",
                    String.valueOf(savedTransfer.getId()),
                    "SUCCESS",
                    Map.of(
                            "senderWalletId", senderWallet.getId(),
                            "senderBalance", senderBalanceBefore.toPlainString(),
                            "recipientWalletId", recipientWallet.getId(),
                            "recipientBalance", recipientBalanceBefore.toPlainString()
                    ),
                    Map.of(
                            "senderWalletId", senderWallet.getId(),
                            "senderBalance", senderWallet.getBalance().toPlainString(),
                            "recipientWalletId", recipientWallet.getId(),
                            "recipientBalance", recipientWallet.getBalance().toPlainString(),
                            "amount", transferAmount.toPlainString(),
                            "currency", senderWallet.getCurrency(),
                            "idempotencyKey", request.idempotencyKey()
                    ),
                    "Atomic double-entry transfer completed"
            );
        }
        log.info("Transfer completed transferId={} senderWalletId={} recipientWalletId={} amount={} currency={}",
                savedTransfer.getId(), senderWallet.getId(), recipientWallet.getId(), transferAmount, senderWallet.getCurrency());

        return TransferResponse.fromEntity(savedTransfer);
    }

    @Transactional
    public TransferResponse transfer(TransferRequest request) {
        return transfer(null, request);
    }

    private static void assertNotOwner(Long actorUserId, Wallet wallet, String message) {
        if (actorUserId != null && Objects.equals(wallet.getOwner().getId(), actorUserId)) {
            throw new UnauthorizedAccessException(message);
        }
    }

    /**
     * Reverses a COMPLETED transfer by creating a compensating REVERSAL transfer and paired
     * ledger entries without ever modifying or deleting original ledger entries.
     */
    @Transactional
    public TransferResponse reverseTransfer(Long actorUserId, Long originalTransferId, ReversalRequest request) {
        if (originalTransferId == null) {
            throw new IllegalArgumentException("Transfer ID is required");
        }
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw new IllegalArgumentException("Reversal reason is required");
        }
        String reason = request.reason().trim();

        Transfer original = transferRepository.findById(originalTransferId)
                .orElseThrow(() -> new TransferNotFoundException("Transfer not found with id: " + originalTransferId));

        if (original.getTransferType() == TransferType.REVERSAL) {
            throw new InvalidTransferStateException("A reversal transfer cannot itself be reversed");
        }
        if (original.getStatus() == TransferStatus.REVERSED || transferRepository.existsByReversalOfTransferId(originalTransferId)) {
            throw new DuplicateReversalException("Transfer id " + originalTransferId + " has already been reversed");
        }
        if (!original.getStatus().canTransitionTo(TransferStatus.REVERSED)) {
            throw new InvalidTransferStateException(String.format(
                    "Transfer id %d in status %s cannot be reversed", originalTransferId, original.getStatus()
            ));
        }

        // Lock both wallets in deterministic ascending order (compensating flow: recipient -> sender)
        Long originalSenderId = original.getSenderWallet().getId();
        Long originalRecipientId = original.getRecipientWallet().getId();
        Long firstId = Math.min(originalSenderId, originalRecipientId);
        Long secondId = Math.max(originalSenderId, originalRecipientId);

        Wallet firstWallet = walletRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new WalletNotFoundException("Wallet not found with id: " + firstId));
        Wallet secondWallet = walletRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new WalletNotFoundException("Wallet not found with id: " + secondId));

        Wallet originalSenderWallet = firstWallet.getId().equals(originalSenderId) ? firstWallet : secondWallet;
        Wallet originalRecipientWallet = firstWallet.getId().equals(originalRecipientId) ? firstWallet : secondWallet;

        assertNotOwner(actorUserId, originalSenderWallet, "You cannot reverse your own transfer");
        assertNotOwner(actorUserId, originalRecipientWallet, "You cannot reverse your own transfer");

        // Re-check under lock to prevent duplicate concurrent reversal
        if (original.getStatus() == TransferStatus.REVERSED || transferRepository.existsByReversalOfTransferId(originalTransferId)) {
            throw new DuplicateReversalException("Transfer id " + originalTransferId + " has already been reversed");
        }

        BigDecimal reversalAmount = original.getAmount().setScale(4, RoundingMode.UNNECESSARY);
        if (originalRecipientWallet.getBalance().compareTo(reversalAmount) < 0) {
            throw new InsufficientBalanceException(String.format(
                    "Insufficient balance in wallet id %d to reverse transfer id %d: available %s %s, required %s",
                    originalRecipientWallet.getId(), originalTransferId,
                    originalRecipientWallet.getBalance(), originalRecipientWallet.getCurrency(), reversalAmount
            ));
        }

        // Move funds back: debit original recipient, credit original sender
        originalRecipientWallet.setBalance(originalRecipientWallet.getBalance().subtract(reversalAmount));
        originalSenderWallet.setBalance(originalSenderWallet.getBalance().add(reversalAmount));

        walletRepository.save(originalRecipientWallet);
        walletRepository.save(originalSenderWallet);

        Transfer reversal = new Transfer(
                originalRecipientWallet,
                originalSenderWallet,
                reversalAmount,
                original.getCurrency(),
                TransferStatus.COMPLETED,
                "reversal-" + originalTransferId
        );
        reversal.setTransferType(TransferType.REVERSAL);
        reversal.setReversalOfTransferId(originalTransferId);
        reversal.setDescription(reason);

        Transfer savedReversal;
        try {
            savedReversal = transferRepository.saveAndFlush(reversal);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateReversalException("Transfer id " + originalTransferId + " has already been reversed");
        }

        // Post compensating double-entry ledger entries
        postDoubleEntry(savedReversal, originalRecipientWallet, originalSenderWallet, reversalAmount);

        // Transition original transfer COMPLETED -> REVERSED (preserving immutable amount & ledger entries)
        TransferStatus previousStatus = original.transitionTo(TransferStatus.REVERSED);
        transferRepository.save(original);

        recordStatusHistory(original, previousStatus, TransferStatus.REVERSED, reason, actorUserId);
        recordStatusHistory(savedReversal, null, TransferStatus.COMPLETED,
                "Compensating reversal for transfer #" + originalTransferId + ": " + reason, actorUserId);

        if (auditService != null) {
            auditService.record(
                    actorUserId,
                    AuditAction.TRANSFER_REVERSED,
                    "TRANSFER",
                    String.valueOf(originalTransferId),
                    "SUCCESS",
                    Map.of("status", previousStatus.name()),
                    Map.of(
                            "status", TransferStatus.REVERSED.name(),
                            "reversalTransferId", savedReversal.getId(),
                            "amount", reversalAmount.toPlainString(),
                            "currency", original.getCurrency(),
                            "reason", reason
                    ),
                    "Transfer reversed via compensating double-entry transfer #" + savedReversal.getId()
            );
        }
        log.info("Transfer reversed originalTransferId={} reversalTransferId={} actorUserId={} amount={} currency={}",
                originalTransferId, savedReversal.getId(), actorUserId, reversalAmount, original.getCurrency());

        return TransferResponse.fromEntity(savedReversal);
    }

    /**
     * Controlled administrative adjustment executed through double-entry accounting
     * against the system treasury wallet. Never directly mutates a wallet balance.
     */
    @Transactional
    public TransferResponse createAdjustment(Long adminUserId, AdjustmentRequest request) {
        if (userRepository == null) {
            throw new IllegalStateException("UserRepository must be configured for adjustment operations");
        }
        if (request == null || request.amount() == null || request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidTransferAmountException("Adjustment amount must be strictly greater than zero");
        }
        if (request.amount().stripTrailingZeros().scale() > 4) {
            throw new InvalidTransferAmountException("Adjustment amount cannot have more than 4 decimal places");
        }
        String normalizedCurrency = request.currency().trim().toUpperCase(Locale.ROOT);
        BigDecimal amount = request.amount().setScale(4, RoundingMode.UNNECESSARY);

        Wallet initialTarget = walletRepository.findById(request.targetWalletId())
                .orElseThrow(() -> new WalletNotFoundException("Target wallet not found with id: " + request.targetWalletId()));

        if (!initialTarget.getCurrency().equalsIgnoreCase(normalizedCurrency)) {
            throw new CurrencyMismatchException(String.format(
                    "Requested currency '%s' does not match target wallet currency '%s'",
                    normalizedCurrency, initialTarget.getCurrency()
            ));
        }

        User treasuryUser = userRepository.findByEmail(WalletService.DEMO_FAUCET_EMAIL)
                .orElseGet(() -> userRepository.save(WalletService.newTreasuryUser()));
        WalletService.requireTreasury(treasuryUser);

        Wallet initialTreasury = walletRepository.findByOwnerIdAndCurrency(treasuryUser.getId(), normalizedCurrency)
                .orElseGet(() -> walletRepository.save(new Wallet(
                        treasuryUser, normalizedCurrency, WalletService.INITIAL_TREASURY_BALANCE
                )));

        if (Objects.equals(initialTreasury.getId(), initialTarget.getId())) {
            throw new SelfTransferException("Cannot adjust the treasury wallet against itself");
        }

        Long senderId = request.direction() == AdjustmentRequest.AdjustmentDirection.CREDIT
                ? initialTreasury.getId()
                : initialTarget.getId();
        Long recipientId = request.direction() == AdjustmentRequest.AdjustmentDirection.CREDIT
                ? initialTarget.getId()
                : initialTreasury.getId();

        // Idempotency check before lock
        Optional<Transfer> existingOpt = transferRepository
                .findBySenderWalletIdAndIdempotencyKey(senderId, request.idempotencyKey().trim());
        if (existingOpt.isPresent()) {
            Transfer existing = existingOpt.get();
            if (Objects.equals(existing.getRecipientWallet().getId(), recipientId)
                    && existing.getAmount().compareTo(amount) == 0
                    && existing.getCurrency().equalsIgnoreCase(normalizedCurrency)) {
                return TransferResponse.fromEntity(existing);
            }
            throw new IdempotencyConflictException("Idempotency key was already used for a different adjustment payload");
        }

        Long firstId = Math.min(senderId, recipientId);
        Long secondId = Math.max(senderId, recipientId);
        Wallet firstWallet = walletRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new WalletNotFoundException("Wallet not found with id: " + firstId));
        Wallet secondWallet = walletRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new WalletNotFoundException("Wallet not found with id: " + secondId));

        Wallet senderWallet = firstWallet.getId().equals(senderId) ? firstWallet : secondWallet;
        Wallet recipientWallet = firstWallet.getId().equals(recipientId) ? firstWallet : secondWallet;

        Wallet targetWallet = senderWallet.getId().equals(request.targetWalletId()) ? senderWallet : recipientWallet;
        assertNotOwner(adminUserId, targetWallet, "You cannot adjust your own wallet");

        // Repeat the idempotency check now that the wallets are locked
        Optional<Transfer> postLockExisting = transferRepository
                .findBySenderWalletIdAndIdempotencyKey(senderId, request.idempotencyKey().trim());
        if (postLockExisting.isPresent()) {
            Transfer existing = postLockExisting.get();
            if (Objects.equals(existing.getRecipientWallet().getId(), recipientId)
                    && existing.getAmount().compareTo(amount) == 0) {
                return TransferResponse.fromEntity(existing);
            }
            throw new IdempotencyConflictException("Idempotency key was already used for a different adjustment payload");
        }

        if (senderWallet.getBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException(String.format(
                    "Insufficient balance in wallet id %d for adjustment: available %s %s, requested %s",
                    senderWallet.getId(), senderWallet.getBalance(), senderWallet.getCurrency(), amount
            ));
        }

        senderWallet.setBalance(senderWallet.getBalance().subtract(amount));
        recipientWallet.setBalance(recipientWallet.getBalance().add(amount));
        walletRepository.save(senderWallet);
        walletRepository.save(recipientWallet);

        Transfer adjustment = new Transfer(
                senderWallet,
                recipientWallet,
                amount,
                normalizedCurrency,
                TransferStatus.COMPLETED,
                request.idempotencyKey().trim()
        );
        adjustment.setTransferType(TransferType.ADJUSTMENT);
        adjustment.setDescription(request.reason().trim());
        Transfer saved = transferRepository.saveAndFlush(adjustment);

        postDoubleEntry(saved, senderWallet, recipientWallet, amount);
        recordStatusHistory(saved, null, TransferStatus.COMPLETED, "Admin adjustment: " + request.reason().trim(), adminUserId);

        if (auditService != null) {
            auditService.record(
                    adminUserId,
                    AuditAction.ADJUSTMENT_POSTED,
                    "TRANSFER",
                    String.valueOf(saved.getId()),
                    "SUCCESS",
                    null,
                    Map.of(
                            "targetWalletId", request.targetWalletId(),
                            "direction", request.direction().name(),
                            "amount", amount.toPlainString(),
                            "currency", normalizedCurrency,
                            "reason", request.reason().trim()
                    ),
                    "Administrative double-entry adjustment posted"
            );
        }

        return TransferResponse.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public TransferResponse getTransferById(Long authenticatedUserId, Long transferId) {
        if (authenticatedUserId == null) {
            throw new IllegalArgumentException("User ID cannot be null");
        }
        if (transferId == null) {
            throw new IllegalArgumentException("Transfer ID cannot be null");
        }

        Transfer transfer = transferRepository.findById(transferId)
                .orElseThrow(() -> new TransferNotFoundException("Transfer not found with id: " + transferId));

        boolean isSenderOwner = Objects.equals(transfer.getSenderWallet().getOwner().getId(), authenticatedUserId);
        boolean isRecipientOwner = Objects.equals(transfer.getRecipientWallet().getOwner().getId(), authenticatedUserId);

        if (!isSenderOwner && !isRecipientOwner) {
            throw new UnauthorizedAccessException("You do not have permission to access this transfer");
        }

        return TransferResponse.fromEntity(transfer);
    }

    @Transactional(readOnly = true)
    public List<TransferStatusHistoryResponse> getTransferHistory(Long actorUserId, Role actorRole, Long transferId) {
        Transfer transfer = transferRepository.findById(transferId)
                .orElseThrow(() -> new TransferNotFoundException("Transfer not found with id: " + transferId));

        boolean isPrivileged = actorRole == Role.ADMIN || actorRole == Role.AUDITOR || actorRole == Role.COMPLIANCE_ANALYST;
        boolean isSender = Objects.equals(transfer.getSenderWallet().getOwner().getId(), actorUserId);
        boolean isRecipient = Objects.equals(transfer.getRecipientWallet().getOwner().getId(), actorUserId);

        if (!isPrivileged && !isSender && !isRecipient) {
            throw new UnauthorizedAccessException("You do not have permission to access this transfer's history");
        }
        if (statusHistoryRepository == null) {
            return List.of();
        }
        return statusHistoryRepository.findByTransferIdOrderByCreatedAtAscIdAsc(transferId)
                .stream()
                .map(TransferStatusHistoryResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<TransferResponse> getUserTransfers(Long authenticatedUserId, Pageable pageable) {
        if (authenticatedUserId == null) {
            throw new IllegalArgumentException("User ID cannot be null");
        }

        Pageable effectivePageable = (pageable != null && pageable.getSort().isSorted())
                ? pageable
                : PageRequest.of(pageable != null ? pageable.getPageNumber() : 0,
                                 pageable != null ? pageable.getPageSize() : 20,
                                 Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        return transferRepository.findByUserId(authenticatedUserId, effectivePageable)
                .map(TransferResponse::fromEntity);
    }

    private void postDoubleEntry(Transfer transfer, Wallet sender, Wallet recipient, BigDecimal amount) {
        if (ledgerService != null) {
            ledgerService.postDoubleEntry(transfer, sender, recipient, amount);
            return;
        }
        LedgerEntry debitEntry = new LedgerEntry(transfer, sender, LedgerEntryType.DEBIT, amount, sender.getCurrency(), sender.getBalance());
        LedgerEntry creditEntry = new LedgerEntry(transfer, recipient, LedgerEntryType.CREDIT, amount, recipient.getCurrency(), recipient.getBalance());
        ledgerEntryRepository.save(debitEntry);
        ledgerEntryRepository.save(creditEntry);
    }

    private void recordStatusHistory(Transfer transfer, TransferStatus from, TransferStatus to, String reason, Long actorId) {
        if (statusHistoryRepository != null) {
            statusHistoryRepository.save(new TransferStatusHistory(transfer, from, to, reason, actorId));
        }
    }

    private void validateRequest(TransferRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Transfer request cannot be null");
        }
        if (request.senderWalletId() == null) {
            throw new IllegalArgumentException("Sender wallet ID is required");
        }
        if (request.recipientWalletId() == null) {
            throw new IllegalArgumentException("Recipient wallet ID is required");
        }
        if (request.senderWalletId().equals(request.recipientWalletId())) {
            throw new SelfTransferException(String.format(
                    "Cannot transfer funds to the same wallet (id: %d)", request.senderWalletId()
            ));
        }
        if (request.idempotencyKey() == null || request.idempotencyKey().isBlank()) {
            throw new IllegalArgumentException("Idempotency key is required");
        }
        if (request.idempotencyKey().length() > 100) {
            throw new IllegalArgumentException("Idempotency key cannot exceed 100 characters");
        }
        if (request.currency() == null || request.currency().trim().length() != 3) {
            throw new CurrencyMismatchException("Valid 3-character ISO currency code is required");
        }
        if (request.amount() == null) {
            throw new InvalidTransferAmountException("Transfer amount is required");
        }
        if (request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidTransferAmountException(String.format(
                    "Transfer amount must be strictly greater than zero (provided: %s)", request.amount()
            ));
        }
        if (request.amount().stripTrailingZeros().scale() > 4) {
            throw new InvalidTransferAmountException(String.format(
                    "Transfer amount cannot have more than 4 decimal places of precision (provided: %s)", request.amount()
            ));
        }
    }

    private void validateCurrencies(String requestedCurrency, Wallet senderWallet, Wallet recipientWallet) {
        if (!senderWallet.getCurrency().equalsIgnoreCase(requestedCurrency)) {
            throw new CurrencyMismatchException(String.format(
                    "Requested currency '%s' does not match sender wallet currency '%s'",
                    requestedCurrency, senderWallet.getCurrency()
            ));
        }
        if (!recipientWallet.getCurrency().equalsIgnoreCase(requestedCurrency)) {
            throw new CurrencyMismatchException(String.format(
                    "Requested currency '%s' does not match recipient wallet currency '%s'",
                    requestedCurrency, recipientWallet.getCurrency()
            ));
        }
    }

    private TransferResponse handleExistingTransfer(Transfer existing, TransferRequest request) {
        boolean sameRecipient = Objects.equals(existing.getRecipientWallet().getId(), request.recipientWalletId());
        boolean sameAmount = existing.getAmount().compareTo(request.amount()) == 0;
        boolean sameCurrency = existing.getCurrency().equalsIgnoreCase(request.currency());

        if (sameRecipient && sameAmount && sameCurrency) {
            return TransferResponse.fromEntity(existing);
        } else {
            throw new IdempotencyConflictException(String.format(
                    "Idempotency key '%s' was already used for a different transfer payload (recipient: %d vs %d, amount: %s vs %s, currency: %s vs %s)",
                    request.idempotencyKey(),
                    existing.getRecipientWallet().getId(), request.recipientWalletId(),
                    existing.getAmount(), request.amount(),
                    existing.getCurrency(), request.currency()
            ));
        }
    }
}
