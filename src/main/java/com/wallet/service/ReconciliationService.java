package com.wallet.service;

import com.wallet.dto.ReconciliationDiscrepancyResponse;
import com.wallet.dto.ReconciliationRunResponse;
import com.wallet.dto.ResolveDiscrepancyRequest;
import com.wallet.entity.*;
import com.wallet.exception.ReconciliationNotFoundException;
import com.wallet.repository.*;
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
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Automated financial reconciliation engine.
 * Verifies wallet balance vs. ledger-derived balance, per-transfer double-entry conservation,
 * reversal completeness, flagged/failed non-posting rules, balance snapshots, and global conservation.
 * Never automatically modifies wallet balances or ledger entries.
 */
@Service
public class ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

    private final AtomicBoolean running = new AtomicBoolean(false);

    private final WalletRepository walletRepository;
    private final TransferRepository transferRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final ReconciliationRunRepository runRepository;
    private final ReconciliationDiscrepancyRepository discrepancyRepository;
    private final AuditService auditService;

    public ReconciliationService(WalletRepository walletRepository,
                                 TransferRepository transferRepository,
                                 LedgerEntryRepository ledgerEntryRepository,
                                 ReconciliationRunRepository runRepository,
                                 ReconciliationDiscrepancyRepository discrepancyRepository,
                                 AuditService auditService) {
        this.walletRepository = walletRepository;
        this.transferRepository = transferRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.runRepository = runRepository;
        this.discrepancyRepository = discrepancyRepository;
        this.auditService = auditService;
    }

    /**
     * Executes a full system-wide reconciliation run. Guarded against overlapping executions.
     */
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ReconciliationRunResponse runReconciliation(ReconciliationType type, Long actorUserId) {
        if (!running.compareAndSet(false, true)) {
            ReconciliationRun skipped = new ReconciliationRun(type, actorUserId);
            skipped.setExecutionStatus(ReconciliationStatus.SKIPPED_OVERLAP);
            skipped.setCompletedAt(Instant.now());
            skipped.setSummary("Skipped because another reconciliation run is currently in progress");
            ReconciliationRun savedSkipped = runRepository.save(skipped);
            log.warn("Reconciliation run skipped due to overlap type={} actorUserId={}", type, actorUserId);
            return ReconciliationRunResponse.fromEntity(savedSkipped);
        }

        try {
            return executeInternal(type, actorUserId);
        } finally {
            running.set(false);
        }
    }

    private ReconciliationRunResponse executeInternal(ReconciliationType type, Long actorUserId) {
        ReconciliationRun run = runRepository.save(new ReconciliationRun(type, actorUserId));
        List<ReconciliationDiscrepancy> discrepancies = new ArrayList<>();
        int checks = 0;

        List<Wallet> wallets = walletRepository.findAll();
        List<Transfer> transfers = transferRepository.findAll();
        List<LedgerEntry> allEntries = ledgerEntryRepository.findAll();

        // Index ledger entries by transfer ID and by wallet ID
        Map<Long, List<LedgerEntry>> entriesByTransfer = new HashMap<>();
        Map<Long, List<LedgerEntry>> entriesByWallet = new HashMap<>();
        BigDecimal globalDebits = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        BigDecimal globalCredits = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

        for (LedgerEntry entry : allEntries) {
            entriesByTransfer.computeIfAbsent(entry.getTransfer().getId(), k -> new ArrayList<>()).add(entry);
            entriesByWallet.computeIfAbsent(entry.getWallet().getId(), k -> new ArrayList<>()).add(entry);
            if (entry.getEntryType() == LedgerEntryType.DEBIT) {
                globalDebits = globalDebits.add(entry.getAmount());
            } else if (entry.getEntryType() == LedgerEntryType.CREDIT) {
                globalCredits = globalCredits.add(entry.getAmount());
            }
        }

        // 1. Wallet-level reconciliation: stored balance vs ledger-derived balance
        BigDecimal totalWalletBalances = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        BigDecimal totalLedgerBalances = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

        for (Wallet wallet : wallets) {
            checks++;
            BigDecimal stored = wallet.getBalance().setScale(4, RoundingMode.HALF_UP);
            totalWalletBalances = totalWalletBalances.add(stored);

            List<LedgerEntry> walletEntries = entriesByWallet.getOrDefault(wallet.getId(), List.of());
            BigDecimal derived = walletEntries.stream()
                    .map(e -> e.getEntryType() == LedgerEntryType.CREDIT ? e.getAmount() : e.getAmount().negate())
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .setScale(4, RoundingMode.HALF_UP);
            totalLedgerBalances = totalLedgerBalances.add(derived);

            // System treasury faucet holds a pre-seeded reserve for demo deposits (external liquidity source).
            // All of its DEBIT/CREDIT entries still participate in global debit-credit conservation above.
            boolean isTreasuryFaucet = wallet.getOwner() != null
                    && WalletService.DEMO_FAUCET_EMAIL.equalsIgnoreCase(wallet.getOwner().getEmail());

            if (isTreasuryFaucet) {
                // The treasury opens with a fixed reserve, so its balance must equal reserve plus ledger movement
                BigDecimal expected = WalletService.INITIAL_TREASURY_BALANCE.add(derived);
                if (stored.compareTo(expected) != 0) {
                    discrepancies.add(new ReconciliationDiscrepancy(
                            run, "TREASURY_BALANCE_MISMATCH", DiscrepancySeverity.CRITICAL, "WALLET", wallet.getId(),
                            expected, stored, stored.subtract(expected),
                            String.format("Treasury wallet #%d (%s) stored balance %s differs from expected balance %s",
                                    wallet.getId(), wallet.getCurrency(), stored, expected)));
                }
            } else if (!walletEntries.isEmpty() && stored.compareTo(derived) != 0) {
                BigDecimal diff = stored.subtract(derived);
                discrepancies.add(new ReconciliationDiscrepancy(
                        run,
                        "WALLET_BALANCE_MISMATCH",
                        DiscrepancySeverity.CRITICAL,
                        "WALLET",
                        wallet.getId(),
                        derived,
                        stored,
                        diff,
                        String.format("Wallet #%d (%s) stored balance %s differs from ledger-derived balance %s (diff: %s)",
                                wallet.getId(), wallet.getCurrency(), stored, derived, diff)
                ));
            } else if (walletEntries.isEmpty() && stored.compareTo(BigDecimal.ZERO) != 0) {
                discrepancies.add(new ReconciliationDiscrepancy(
                        run,
                        "UNLEDGERED_OPENING_BALANCE",
                        DiscrepancySeverity.CRITICAL,
                        "WALLET",
                        wallet.getId(),
                        BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP),
                        stored,
                        stored,
                        String.format("Wallet #%d (%s) has non-zero balance %s with no ledger entries",
                                wallet.getId(), wallet.getCurrency(), stored)
                ));
            }

            // Check negative balance_after snapshots
            for (LedgerEntry entry : walletEntries) {
                if (entry.getBalanceAfter() != null && entry.getBalanceAfter().compareTo(BigDecimal.ZERO) < 0) {
                    discrepancies.add(new ReconciliationDiscrepancy(
                            run,
                            "NEGATIVE_BALANCE_SNAPSHOT",
                            DiscrepancySeverity.HIGH,
                            "LEDGER_ENTRY",
                            entry.getId(),
                            BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP),
                            entry.getBalanceAfter(),
                            entry.getBalanceAfter(),
                            String.format("Ledger entry #%d on wallet #%d recorded negative balance_after %s",
                                    entry.getId(), wallet.getId(), entry.getBalanceAfter())
                    ));
                }
            }
        }

        // 2. Transaction-level reconciliation
        Map<Long, Transfer> reversalByOriginalId = new HashMap<>();
        for (Transfer t : transfers) {
            if (t.getTransferType() == TransferType.REVERSAL && t.getReversalOfTransferId() != null) {
                reversalByOriginalId.put(t.getReversalOfTransferId(), t);
            }
        }

        for (Transfer transfer : transfers) {
            checks++;
            List<LedgerEntry> txEntries = entriesByTransfer.getOrDefault(transfer.getId(), List.of());

            if (transfer.getStatus() == TransferStatus.COMPLETED || transfer.getStatus() == TransferStatus.REVERSED) {
                if (txEntries.isEmpty()) {
                    discrepancies.add(new ReconciliationDiscrepancy(
                            run,
                            "MISSING_LEDGER_ENTRIES",
                            DiscrepancySeverity.CRITICAL,
                            "TRANSFER",
                            transfer.getId(),
                            transfer.getAmount().multiply(BigDecimal.valueOf(2)),
                            BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP),
                            transfer.getAmount(),
                            String.format("Transfer #%d (%s) has no ledger entries", transfer.getId(), transfer.getStatus())
                    ));
                } else {
                    BigDecimal txDebits = txEntries.stream()
                            .filter(e -> e.getEntryType() == LedgerEntryType.DEBIT)
                            .map(LedgerEntry::getAmount)
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                            .setScale(4, RoundingMode.HALF_UP);
                    BigDecimal txCredits = txEntries.stream()
                            .filter(e -> e.getEntryType() == LedgerEntryType.CREDIT)
                            .map(LedgerEntry::getAmount)
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                            .setScale(4, RoundingMode.HALF_UP);

                    if (txDebits.compareTo(txCredits) != 0) {
                        discrepancies.add(new ReconciliationDiscrepancy(
                                run,
                                "UNBALANCED_TRANSFER",
                                DiscrepancySeverity.CRITICAL,
                                "TRANSFER",
                                transfer.getId(),
                                txDebits,
                                txCredits,
                                txDebits.subtract(txCredits),
                                String.format("Transfer #%d debits (%s) do not equal credits (%s)",
                                        transfer.getId(), txDebits, txCredits)
                        ));
                    }

                    if (txDebits.compareTo(transfer.getAmount()) != 0) {
                        discrepancies.add(new ReconciliationDiscrepancy(
                                run,
                                "TRANSFER_AMOUNT_MISMATCH",
                                DiscrepancySeverity.HIGH,
                                "TRANSFER",
                                transfer.getId(),
                                transfer.getAmount(),
                                txDebits,
                                transfer.getAmount().subtract(txDebits),
                                String.format("Transfer #%d amount (%s) differs from posted debit total (%s)",
                                        transfer.getId(), transfer.getAmount(), txDebits)
                        ));
                    }

                    if (txEntries.size() != 2) {
                        discrepancies.add(new ReconciliationDiscrepancy(
                                run,
                                "UNEXPECTED_ENTRY_COUNT",
                                DiscrepancySeverity.MEDIUM,
                                "TRANSFER",
                                transfer.getId(),
                                BigDecimal.valueOf(2),
                                BigDecimal.valueOf(txEntries.size()),
                                BigDecimal.valueOf(txEntries.size() - 2),
                                String.format("Transfer #%d expected 2 ledger entries but found %d",
                                        transfer.getId(), txEntries.size())
                        ));
                    }
                }

                // Reversed transfer must have a compensating reversal transfer
                if (transfer.getStatus() == TransferStatus.REVERSED && !reversalByOriginalId.containsKey(transfer.getId())) {
                    discrepancies.add(new ReconciliationDiscrepancy(
                            run,
                            "MISSING_REVERSAL_TRANSFER",
                            DiscrepancySeverity.CRITICAL,
                            "TRANSFER",
                            transfer.getId(),
                            transfer.getAmount(),
                            BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP),
                            transfer.getAmount(),
                            String.format("Transfer #%d is marked REVERSED but has no compensating REVERSAL transfer",
                                    transfer.getId())
                    ));
                }
            } else {
                // FLAGGED, PENDING, FAILED, CANCELLED must have ZERO ledger postings
                if (!txEntries.isEmpty()) {
                    discrepancies.add(new ReconciliationDiscrepancy(
                            run,
                            "UNINTENDED_LEDGER_POSTING",
                            DiscrepancySeverity.CRITICAL,
                            "TRANSFER",
                            transfer.getId(),
                            BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP),
                            BigDecimal.valueOf(txEntries.size()),
                            BigDecimal.valueOf(txEntries.size()),
                            String.format("Transfer #%d in status %s unexpectedly has %d ledger entries",
                                    transfer.getId(), transfer.getStatus(), txEntries.size())
                    ));
                }
            }
        }

        // 3. Global double-entry conservation check
        checks++;
        if (globalDebits.compareTo(globalCredits) != 0) {
            discrepancies.add(new ReconciliationDiscrepancy(
                    run,
                    "GLOBAL_DEBIT_CREDIT_IMBALANCE",
                    DiscrepancySeverity.CRITICAL,
                    "SYSTEM",
                    null,
                    globalDebits,
                    globalCredits,
                    globalDebits.subtract(globalCredits),
                    String.format("Global ledger debits (%s) do not equal global credits (%s)",
                            globalDebits, globalCredits)
            ));
        }

        if (!discrepancies.isEmpty()) {
            discrepancyRepository.saveAll(discrepancies);
        }

        run.setTotalRecordsChecked(checks);
        run.setDiscrepancyCount(discrepancies.size());
        run.setTotalDebits(globalDebits);
        run.setTotalCredits(globalCredits);
        run.setTotalWalletBalances(totalWalletBalances);
        run.setTotalLedgerBalances(totalLedgerBalances);
        run.setExecutionStatus(ReconciliationStatus.COMPLETED);
        run.setCompletedAt(Instant.now());
        run.setSummary(discrepancies.isEmpty()
                ? String.format("Reconciliation clean: %d checks passed with 0 discrepancies", checks)
                : String.format("Reconciliation completed: %d checks performed, %d discrepancies detected", checks, discrepancies.size()));

        ReconciliationRun savedRun = runRepository.save(run);

        if (auditService != null) {
            auditService.record(
                    actorUserId,
                    AuditAction.RECONCILIATION_RUN,
                    "RECONCILIATION_RUN",
                    String.valueOf(savedRun.getId()),
                    "SUCCESS",
                    null,
                    Map.of(
                            "type", type.name(),
                            "checks", checks,
                            "discrepancies", discrepancies.size(),
                            "totalDebits", globalDebits.toPlainString(),
                            "totalCredits", globalCredits.toPlainString()
                    ),
                    savedRun.getSummary()
            );
        }
        log.info("Reconciliation runId={} type={} checks={} discrepancies={} globalDebits={} globalCredits={}",
                savedRun.getId(), type, checks, discrepancies.size(), globalDebits, globalCredits);

        return ReconciliationRunResponse.fromEntity(savedRun);
    }

    @Transactional(readOnly = true)
    public ReconciliationRunResponse getLatestRun() {
        ReconciliationRun latest = runRepository.findTopByOrderByStartedAtDescIdDesc()
                .orElseThrow(() -> new ReconciliationNotFoundException("No reconciliation runs have been executed yet"));
        return ReconciliationRunResponse.fromEntity(latest);
    }

    @Transactional(readOnly = true)
    public Page<ReconciliationRunResponse> getRunHistory(Pageable pageable) {
        Pageable effective = (pageable != null)
                ? PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())
                : PageRequest.of(0, 20);
        return runRepository.findAllByOrderByStartedAtDescIdDesc(effective)
                .map(ReconciliationRunResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public ReconciliationRunResponse getRunById(Long runId) {
        ReconciliationRun run = runRepository.findById(runId)
                .orElseThrow(() -> new ReconciliationNotFoundException("Reconciliation run not found with id: " + runId));
        return ReconciliationRunResponse.fromEntity(run);
    }

    @Transactional(readOnly = true)
    public Page<ReconciliationDiscrepancyResponse> getDiscrepancies(
            Long runId,
            DiscrepancySeverity severity,
            DiscrepancyResolutionStatus resolutionStatus,
            Pageable pageable) {
        Pageable effective = (pageable != null && pageable.getSort().isSorted())
                ? pageable
                : PageRequest.of(
                        pageable != null ? pageable.getPageNumber() : 0,
                        pageable != null ? pageable.getPageSize() : 20,
                        Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        return discrepancyRepository.search(runId, severity, resolutionStatus, effective)
                .map(ReconciliationDiscrepancyResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public ReconciliationDiscrepancyResponse getDiscrepancyById(Long id) {
        ReconciliationDiscrepancy d = discrepancyRepository.findById(id)
                .orElseThrow(() -> new ReconciliationNotFoundException("Reconciliation discrepancy not found with id: " + id));
        return ReconciliationDiscrepancyResponse.fromEntity(d);
    }

    @Transactional
    public ReconciliationDiscrepancyResponse updateDiscrepancyStatus(Long adminUserId,
                                                                       Long discrepancyId,
                                                                       ResolveDiscrepancyRequest request) {
        ReconciliationDiscrepancy d = discrepancyRepository.findById(discrepancyId)
                .orElseThrow(() -> new ReconciliationNotFoundException("Reconciliation discrepancy not found with id: " + discrepancyId));

        DiscrepancyResolutionStatus previous = d.getResolutionStatus();
        d.setResolutionStatus(request.status());
        d.setResolutionNote(request.note().trim());
        d.setResolvedByUserId(adminUserId);
        if (request.status() == DiscrepancyResolutionStatus.RESOLVED) {
            d.setResolvedAt(Instant.now());
        }

        ReconciliationDiscrepancy saved = discrepancyRepository.save(d);

        if (auditService != null) {
            auditService.record(
                    adminUserId,
                    AuditAction.DISCREPANCY_UPDATED,
                    "RECONCILIATION_DISCREPANCY",
                    String.valueOf(saved.getId()),
                    "SUCCESS",
                    Map.of("resolutionStatus", previous.name()),
                    Map.of("resolutionStatus", saved.getResolutionStatus().name(), "note", saved.getResolutionNote()),
                    "Admin updated reconciliation discrepancy status"
            );
        }

        return ReconciliationDiscrepancyResponse.fromEntity(saved);
    }
}
