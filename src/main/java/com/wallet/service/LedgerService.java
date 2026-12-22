package com.wallet.service;

import com.wallet.dto.LedgerEntryResponse;
import com.wallet.dto.TransferLedgerResponse;
import com.wallet.dto.WalletBalanceResponse;
import com.wallet.entity.*;
import com.wallet.exception.LedgerImbalanceException;
import com.wallet.exception.TransferNotFoundException;
import com.wallet.exception.UnauthorizedAccessException;
import com.wallet.exception.WalletNotFoundException;
import com.wallet.repository.LedgerEntryRepository;
import com.wallet.repository.TransferRepository;
import com.wallet.repository.WalletRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Authoritative double-entry ledger service.
 * Enforces balanced debit/credit postings with point-in-time balanceAfter snapshots
 * and provides RBAC-checked read-only ledger APIs.
 */
@Service
public class LedgerService {

    private final LedgerEntryRepository ledgerEntryRepository;
    private final WalletRepository walletRepository;
    private final TransferRepository transferRepository;

    public LedgerService(LedgerEntryRepository ledgerEntryRepository,
                         WalletRepository walletRepository,
                         TransferRepository transferRepository) {
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.walletRepository = walletRepository;
        this.transferRepository = transferRepository;
    }

    /**
     * Posts a balanced DEBIT and CREDIT entry pair for a completed transfer.
     * Both wallets must already be locked and updated with their new balances before calling.
     */
    @Transactional
    public List<LedgerEntry> postDoubleEntry(Transfer transfer,
                                             Wallet senderWallet,
                                             Wallet recipientWallet,
                                             BigDecimal amount) {
        BigDecimal scaledAmount = amount.setScale(4, RoundingMode.UNNECESSARY);
        if (scaledAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new LedgerImbalanceException("Ledger entry amount must be strictly positive");
        }
        if (!senderWallet.getCurrency().equalsIgnoreCase(recipientWallet.getCurrency())) {
            throw new LedgerImbalanceException("Double-entry currencies must match between debit and credit wallets");
        }

        String currency = senderWallet.getCurrency();
        LedgerEntry debitEntry = new LedgerEntry(
                transfer,
                senderWallet,
                LedgerEntryType.DEBIT,
                scaledAmount,
                currency,
                senderWallet.getBalance()
        );
        LedgerEntry creditEntry = new LedgerEntry(
                transfer,
                recipientWallet,
                LedgerEntryType.CREDIT,
                scaledAmount,
                currency,
                recipientWallet.getBalance()
        );

        LedgerEntry savedDebit = ledgerEntryRepository.save(debitEntry);
        LedgerEntry savedCredit = ledgerEntryRepository.save(creditEntry);

        // Conservation check: total debits must strictly equal total credits
        if (savedDebit.getAmount().compareTo(savedCredit.getAmount()) != 0) {
            throw new LedgerImbalanceException("Double-entry conservation violated for transfer id " + transfer.getId());
        }

        return List.of(savedDebit, savedCredit);
    }

    @Transactional(readOnly = true)
    public Page<LedgerEntryResponse> getWalletLedger(
            Long actorUserId,
            Role actorRole,
            Long walletId,
            TransferType transferType,
            LedgerEntryType entryType,
            Instant fromTime,
            Instant toTime,
            Pageable pageable) {

        Wallet wallet = walletRepository.findById(walletId)
                .orElseThrow(() -> new WalletNotFoundException("Wallet not found with id: " + walletId));

        assertWalletReadAccess(actorUserId, actorRole, wallet);

        Pageable effectivePageable = (pageable != null && pageable.getSort().isSorted())
                ? pageable
                : PageRequest.of(
                        pageable != null ? pageable.getPageNumber() : 0,
                        pageable != null ? pageable.getPageSize() : 20,
                        Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        return ledgerEntryRepository.searchByWallet(walletId, transferType, entryType, fromTime, toTime, effectivePageable)
                .map(LedgerEntryResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public TransferLedgerResponse getTransferLedger(Long actorUserId, Role actorRole, Long transferId) {
        Transfer transfer = transferRepository.findById(transferId)
                .orElseThrow(() -> new TransferNotFoundException("Transfer not found with id: " + transferId));

        boolean isPrivileged = isOversightRole(actorRole);
        boolean isSender = Objects.equals(transfer.getSenderWallet().getOwner().getId(), actorUserId);
        boolean isRecipient = Objects.equals(transfer.getRecipientWallet().getOwner().getId(), actorUserId);

        if (!isPrivileged && !isSender && !isRecipient) {
            throw new UnauthorizedAccessException("You do not have permission to access this transfer's ledger entries");
        }

        List<LedgerEntry> entries = ledgerEntryRepository.findByTransferIdOrderByIdAsc(transferId);
        BigDecimal totalDebits = entries.stream()
                .filter(e -> e.getEntryType() == LedgerEntryType.DEBIT)
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(4, RoundingMode.HALF_UP);
        BigDecimal totalCredits = entries.stream()
                .filter(e -> e.getEntryType() == LedgerEntryType.CREDIT)
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(4, RoundingMode.HALF_UP);

        boolean balanced = !entries.isEmpty() && totalDebits.compareTo(totalCredits) == 0;

        return new TransferLedgerResponse(
                transferId,
                totalDebits,
                totalCredits,
                balanced,
                entries.stream().map(LedgerEntryResponse::fromEntity).toList()
        );
    }

    @Transactional(readOnly = true)
    public WalletBalanceResponse getWalletLedgerBalance(Long actorUserId, Role actorRole, Long walletId) {
        Wallet wallet = walletRepository.findById(walletId)
                .orElseThrow(() -> new WalletNotFoundException("Wallet not found with id: " + walletId));

        assertWalletReadAccess(actorUserId, actorRole, wallet);

        List<LedgerEntry> walletEntries = ledgerEntryRepository.findByWalletId(walletId);
        boolean hasEntries = !walletEntries.isEmpty();

        BigDecimal derived = ledgerEntryRepository.calculateWalletLedgerBalance(walletId)
                .setScale(4, RoundingMode.HALF_UP);
        BigDecimal cached = wallet.getBalance().setScale(4, RoundingMode.HALF_UP);
        boolean reconciled = derived.compareTo(cached) == 0;

        return new WalletBalanceResponse(
                wallet.getId(),
                wallet.getCurrency(),
                cached,
                derived,
                hasEntries,
                reconciled
        );
    }

    private void assertWalletReadAccess(Long actorUserId, Role actorRole, Wallet wallet) {
        if (isOversightRole(actorRole)) {
            return;
        }
        if (!Objects.equals(wallet.getOwner().getId(), actorUserId)) {
            throw new UnauthorizedAccessException("You do not have permission to access this wallet's ledger");
        }
    }

    private boolean isOversightRole(Role role) {
        return role == Role.ADMIN || role == Role.AUDITOR || role == Role.COMPLIANCE_ANALYST;
    }
}
