package com.wallet.service;

import com.wallet.dto.FraudCaseResponse;
import com.wallet.dto.FraudDecisionRequest;
import com.wallet.entity.*;
import com.wallet.exception.*;
import com.wallet.repository.FraudCaseRepository;
import com.wallet.repository.TransferRepository;
import com.wallet.repository.TransferStatusHistoryRepository;
import com.wallet.repository.WalletRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Map;

/**
 * Manages compliance review of flagged transfers.
 * Funds are only moved when an OPEN fraud case is explicitly APPROVED under wallet locks.
 */
@Service
public class FraudCaseService {

    private static final Logger log = LoggerFactory.getLogger(FraudCaseService.class);

    private final FraudCaseRepository fraudCaseRepository;
    private final TransferRepository transferRepository;
    private final WalletRepository walletRepository;
    private final LedgerService ledgerService;
    private final TransferStatusHistoryRepository statusHistoryRepository;
    private final AuditService auditService;

    public FraudCaseService(FraudCaseRepository fraudCaseRepository,
                            TransferRepository transferRepository,
                            WalletRepository walletRepository,
                            LedgerService ledgerService,
                            TransferStatusHistoryRepository statusHistoryRepository,
                            AuditService auditService) {
        this.fraudCaseRepository = fraudCaseRepository;
        this.transferRepository = transferRepository;
        this.walletRepository = walletRepository;
        this.ledgerService = ledgerService;
        this.statusHistoryRepository = statusHistoryRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public Page<FraudCaseResponse> listCases(FraudRiskLevel riskLevel,
                                             FraudReviewStatus reviewStatus,
                                             Pageable pageable) {
        Pageable effective = (pageable != null && pageable.getSort().isSorted())
                ? pageable
                : PageRequest.of(
                        pageable != null ? pageable.getPageNumber() : 0,
                        pageable != null ? pageable.getPageSize() : 20,
                        Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        return fraudCaseRepository.search(riskLevel, reviewStatus, effective)
                .map(FraudCaseResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public FraudCaseResponse getCaseById(Long caseId) {
        FraudCase fraudCase = fraudCaseRepository.findById(caseId)
                .orElseThrow(() -> new FraudCaseNotFoundException("Fraud case not found with id: " + caseId));
        return FraudCaseResponse.fromEntity(fraudCase);
    }

    private static void assertIndependentReviewer(Long reviewerId, Transfer transfer) {
        if (reviewerId != null && (reviewerId.equals(transfer.getSenderWallet().getOwner().getId())
                || reviewerId.equals(transfer.getRecipientWallet().getOwner().getId()))) {
            throw new com.wallet.exception.UnauthorizedAccessException("You cannot review your own transfer");
        }
    }

    @Transactional
    public FraudCaseResponse approveCase(Long reviewerId, Long caseId, FraudDecisionRequest request) {
        FraudCase fraudCase = fraudCaseRepository.findById(caseId)
                .orElseThrow(() -> new FraudCaseNotFoundException("Fraud case not found with id: " + caseId));

        if (fraudCase.getReviewStatus() != FraudReviewStatus.OPEN) {
            throw new InvalidTransferStateException("Fraud case " + caseId + " has already been reviewed (" + fraudCase.getReviewStatus() + ")");
        }

        Transfer transfer = fraudCase.getTransfer();
        assertIndependentReviewer(reviewerId, transfer);
        if (transfer.getStatus() != TransferStatus.FLAGGED) {
            throw new InvalidTransferStateException("Transfer " + transfer.getId() + " is not in FLAGGED status (" + transfer.getStatus() + ")");
        }

        // Lock both wallets in deterministic ascending order before moving funds
        Long senderId = transfer.getSenderWallet().getId();
        Long recipientId = transfer.getRecipientWallet().getId();
        Long firstId = Math.min(senderId, recipientId);
        Long secondId = Math.max(senderId, recipientId);

        Wallet firstWallet = walletRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new WalletNotFoundException("Wallet not found with id: " + firstId));
        Wallet secondWallet = walletRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new WalletNotFoundException("Wallet not found with id: " + secondId));

        Wallet senderWallet = firstWallet.getId().equals(senderId) ? firstWallet : secondWallet;
        Wallet recipientWallet = firstWallet.getId().equals(recipientId) ? firstWallet : secondWallet;

        BigDecimal amount = transfer.getAmount().setScale(4, RoundingMode.UNNECESSARY);
        if (senderWallet.getBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException(String.format(
                    "Insufficient balance in sender wallet id %d to settle approved transfer id %d: available %s, required %s",
                    senderWallet.getId(), transfer.getId(), senderWallet.getBalance(), amount
            ));
        }

        BigDecimal senderBefore = senderWallet.getBalance();
        BigDecimal recipientBefore = recipientWallet.getBalance();

        senderWallet.setBalance(senderWallet.getBalance().subtract(amount));
        recipientWallet.setBalance(recipientWallet.getBalance().add(amount));
        walletRepository.save(senderWallet);
        walletRepository.save(recipientWallet);

        TransferStatus prevStatus = transfer.transitionTo(TransferStatus.COMPLETED);
        transfer.setDescription("Approved after fraud review");
        transferRepository.save(transfer);

        ledgerService.postDoubleEntry(transfer, senderWallet, recipientWallet, amount);

        String reason = request.reason().trim();
        fraudCase.setReviewStatus(FraudReviewStatus.APPROVED);
        fraudCase.setReviewerId(reviewerId);
        fraudCase.setReviewedAt(Instant.now());
        fraudCase.setReviewDecision("APPROVED");
        fraudCase.setReviewReason(reason);
        FraudCase savedCase = fraudCaseRepository.save(fraudCase);

        statusHistoryRepository.save(new TransferStatusHistory(
                transfer, prevStatus, TransferStatus.COMPLETED, "Approved by compliance: " + reason, reviewerId));

        auditService.record(
                reviewerId,
                AuditAction.FRAUD_CASE_APPROVED,
                "FRAUD_CASE",
                String.valueOf(savedCase.getId()),
                "SUCCESS",
                Map.of("reviewStatus", "OPEN", "transferStatus", "FLAGGED",
                        "senderBalance", senderBefore.toPlainString(),
                        "recipientBalance", recipientBefore.toPlainString()),
                Map.of("reviewStatus", "APPROVED", "transferStatus", "COMPLETED",
                        "transferId", transfer.getId(),
                        "senderBalance", senderWallet.getBalance().toPlainString(),
                        "recipientBalance", recipientWallet.getBalance().toPlainString(),
                        "reason", reason),
                "Fraud case approved and transfer settled via double-entry ledger"
        );
        log.info("Fraud case approved caseId={} transferId={} reviewerId={}", savedCase.getId(), transfer.getId(), reviewerId);

        return FraudCaseResponse.fromEntity(savedCase);
    }

    @Transactional
    public FraudCaseResponse rejectCase(Long reviewerId, Long caseId, FraudDecisionRequest request) {
        FraudCase fraudCase = fraudCaseRepository.findById(caseId)
                .orElseThrow(() -> new FraudCaseNotFoundException("Fraud case not found with id: " + caseId));

        if (fraudCase.getReviewStatus() != FraudReviewStatus.OPEN) {
            throw new InvalidTransferStateException("Fraud case " + caseId + " has already been reviewed (" + fraudCase.getReviewStatus() + ")");
        }

        Transfer transfer = fraudCase.getTransfer();
        assertIndependentReviewer(reviewerId, transfer);
        if (transfer.getStatus() != TransferStatus.FLAGGED) {
            throw new InvalidTransferStateException("Transfer " + transfer.getId() + " is not in FLAGGED status (" + transfer.getStatus() + ")");
        }

        String reason = request.reason().trim();
        TransferStatus prevStatus = transfer.transitionTo(TransferStatus.FAILED);
        transfer.setFailureReason("Rejected by compliance review: " + reason);
        transferRepository.save(transfer);

        fraudCase.setReviewStatus(FraudReviewStatus.REJECTED);
        fraudCase.setReviewerId(reviewerId);
        fraudCase.setReviewedAt(Instant.now());
        fraudCase.setReviewDecision("REJECTED");
        fraudCase.setReviewReason(reason);
        FraudCase savedCase = fraudCaseRepository.save(fraudCase);

        statusHistoryRepository.save(new TransferStatusHistory(
                transfer, prevStatus, TransferStatus.FAILED, "Rejected by compliance: " + reason, reviewerId));

        auditService.record(
                reviewerId,
                AuditAction.FRAUD_CASE_REJECTED,
                "FRAUD_CASE",
                String.valueOf(savedCase.getId()),
                "SUCCESS",
                Map.of("reviewStatus", "OPEN", "transferStatus", "FLAGGED"),
                Map.of("reviewStatus", "REJECTED", "transferStatus", "FAILED",
                        "transferId", transfer.getId(), "reason", reason),
                "Fraud case rejected; no funds moved"
        );
        log.info("Fraud case rejected caseId={} transferId={} reviewerId={}", savedCase.getId(), transfer.getId(), reviewerId);

        return FraudCaseResponse.fromEntity(savedCase);
    }
}
