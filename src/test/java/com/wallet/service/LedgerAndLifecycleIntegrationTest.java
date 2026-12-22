package com.wallet.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wallet.dto.AdjustmentRequest;
import com.wallet.dto.DemoDepositRequest;
import com.wallet.dto.ReversalRequest;
import com.wallet.dto.TransferRequest;
import com.wallet.entity.*;
import com.wallet.exception.InsufficientBalanceException;
import com.wallet.exception.InvalidTransferStateException;
import com.wallet.repository.*;
import com.wallet.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests for Phase 3 (Double-Entry Ledger, Snapshots, Reversals, Adjustments)
 * and Phase 4 (Transaction Lifecycle, Idempotency Races, Concurrent Overdraft Prevention).
 * Runs on H2 in PostgreSQL compatibility mode.
 */
@SpringBootTest
@AutoConfigureMockMvc
class LedgerAndLifecycleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private TransferStatusHistoryRepository statusHistoryRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private TransferService transferService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private User alice;
    private User bob;
    private User admin;
    private User compliance;
    private User auditor;

    private String aliceToken;
    private String bobToken;
    private String adminToken;
    private String complianceToken;
    private String auditorToken;

    private Wallet aliceWallet;
    private Wallet bobWallet;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM ledger_entries");
        jdbcTemplate.execute("DELETE FROM fraud_cases");
        jdbcTemplate.execute("DELETE FROM transfer_status_history");
        jdbcTemplate.execute("DELETE FROM transfers");
        jdbcTemplate.execute("DELETE FROM reconciliation_discrepancies");
        jdbcTemplate.execute("DELETE FROM reconciliation_runs");
        jdbcTemplate.execute("DELETE FROM wallets");
        jdbcTemplate.execute("DELETE FROM users");

        alice = userRepository.save(new User("Alice", "alice.p3@example.com", passwordEncoder.encode("Password123!"), Role.CUSTOMER));
        bob = userRepository.save(new User("Bob", "bob.p3@example.com", passwordEncoder.encode("Password123!"), Role.CUSTOMER));
        admin = userRepository.save(new User("Admin", "admin.p3@example.com", passwordEncoder.encode("Password123!"), Role.ADMIN));
        compliance = userRepository.save(new User("Compliance", "comp.p3@example.com", passwordEncoder.encode("Password123!"), Role.COMPLIANCE_ANALYST));
        auditor = userRepository.save(new User("Auditor", "aud.p3@example.com", passwordEncoder.encode("Password123!"), Role.AUDITOR));

        aliceToken = "Bearer " + jwtService.generateToken(alice);
        bobToken = "Bearer " + jwtService.generateToken(bob);
        adminToken = "Bearer " + jwtService.generateToken(admin);
        complianceToken = "Bearer " + jwtService.generateToken(compliance);
        auditorToken = "Bearer " + jwtService.generateToken(auditor);

        aliceWallet = walletRepository.save(new Wallet(alice, "USD", BigDecimal.ZERO));
        bobWallet = walletRepository.save(new Wallet(bob, "USD", BigDecimal.ZERO));
    }

    private void fundWallet(String userToken, Long walletId, String amount, String key) throws Exception {
        mockMvc.perform(post("/api/wallets/" + walletId + "/deposit")
                        .header("Authorization", userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DemoDepositRequest(new BigDecimal(amount), key))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Double-entry ledger records balanceAfter snapshots and reconciles with wallet balance")
    void ledgerSnapshotsAndReconciledBalance() throws Exception {
        fundWallet(aliceToken, aliceWallet.getId(), "500.0000", "fund-alice-1");

        String txJson = mockMvc.perform(post("/api/transfers")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransferRequest(
                                aliceWallet.getId(), bobWallet.getId(), new BigDecimal("125.5000"), "USD", "tx-snap-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transferType").value("P2P"))
                .andExpect(jsonPath("$.completedAt").exists())
                .andReturn().getResponse().getContentAsString();
        Long transferId = objectMapper.readTree(txJson).get("id").asLong();

        // Check transfer ledger API: balanced debits == credits
        mockMvc.perform(get("/api/transfers/" + transferId + "/ledger")
                        .header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanced").value(true))
                .andExpect(jsonPath("$.totalDebits").value(125.5))
                .andExpect(jsonPath("$.totalCredits").value(125.5))
                .andExpect(jsonPath("$.entries", hasSize(2)));

        // Check Alice's wallet ledger balance API: 500 - 125.50 = 374.50
        mockMvc.perform(get("/api/wallets/" + aliceWallet.getId() + "/ledger/balance")
                        .header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.walletBalance").value(374.5))
                .andExpect(jsonPath("$.ledgerDerivedBalance").value(374.5))
                .andExpect(jsonPath("$.reconciled").value(true));

        // Filter wallet ledger by direction and type
        mockMvc.perform(get("/api/wallets/" + aliceWallet.getId() + "/ledger?entryType=DEBIT&transferType=P2P")
                        .header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].balanceAfter").value(374.5));

        // IDOR check: Bob cannot view Alice's wallet ledger
        mockMvc.perform(get("/api/wallets/" + aliceWallet.getId() + "/ledger")
                        .header("Authorization", bobToken))
                .andExpect(status().isForbidden());

        // Oversight role (AUDITOR) can view Alice's wallet ledger read-only
        mockMvc.perform(get("/api/wallets/" + aliceWallet.getId() + "/ledger")
                        .header("Authorization", auditorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)));
    }

    @Test
    @DisplayName("LedgerEntry entity enforces immutability via lifecycle callbacks")
    void ledgerEntryIsImmutable() throws Exception {
        fundWallet(aliceToken, aliceWallet.getId(), "100.0000", "fund-immut-1");
        LedgerEntry entry = ledgerEntryRepository.findByWalletId(aliceWallet.getId()).getFirst();

        var preUpdate = LedgerEntry.class.getDeclaredMethod("onUpdate");
        preUpdate.setAccessible(true);
        var updateEx = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> preUpdate.invoke(entry));
        assertInstanceOf(UnsupportedOperationException.class, updateEx.getCause());

        var preRemove = LedgerEntry.class.getDeclaredMethod("onRemove");
        preRemove.setAccessible(true);
        var removeEx = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> preRemove.invoke(entry));
        assertInstanceOf(UnsupportedOperationException.class, removeEx.getCause());
    }

    @Test
    @DisplayName("Reversal creates compensating ledger entries, preserves original entries, blocks duplicates and unauthorized roles")
    void transferReversalFlowAndDuplicatePrevention() throws Exception {
        fundWallet(aliceToken, aliceWallet.getId(), "300.0000", "fund-rev-1");

        String txJson = mockMvc.perform(post("/api/transfers")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransferRequest(
                                aliceWallet.getId(), bobWallet.getId(), new BigDecimal("80.0000"), "USD", "tx-rev-orig"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Long origId = objectMapper.readTree(txJson).get("id").asLong();

        // CUSTOMER and AUDITOR cannot reverse transfers
        mockMvc.perform(post("/api/transfers/" + origId + "/reverse")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReversalRequest("Customer request"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/transfers/" + origId + "/reverse")
                        .header("Authorization", auditorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReversalRequest("Auditor attempt"))))
                .andExpect(status().isForbidden());

        // COMPLIANCE_ANALYST can reverse
        String revJson = mockMvc.perform(post("/api/transfers/" + origId + "/reverse")
                        .header("Authorization", complianceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReversalRequest("Confirmed duplicate payment"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transferType").value("REVERSAL"))
                .andExpect(jsonPath("$.reversalOfTransferId").value(origId))
                .andExpect(jsonPath("$.amount").value(80.0))
                .andReturn().getResponse().getContentAsString();
        Long revId = objectMapper.readTree(revJson).get("id").asLong();

        // Original transfer transitioned to REVERSED; original 2 ledger entries still intact
        Transfer originalReloaded = transferRepository.findById(origId).orElseThrow();
        assertEquals(TransferStatus.REVERSED, originalReloaded.getStatus());
        assertEquals(2, ledgerEntryRepository.findByTransferId(origId).size());
        assertEquals(2, ledgerEntryRepository.findByTransferId(revId).size());

        // Balances restored to 300.0000 and 0.0000 and match ledger
        assertEquals(0, new BigDecimal("300.0000").compareTo(ledgerEntryRepository.calculateWalletLedgerBalance(aliceWallet.getId())));
        assertEquals(0, BigDecimal.ZERO.compareTo(ledgerEntryRepository.calculateWalletLedgerBalance(bobWallet.getId())));

        // Duplicate reversal rejected with 409 Conflict
        mockMvc.perform(post("/api/transfers/" + origId + "/reverse")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReversalRequest("Second reversal attempt"))))
                .andExpect(status().isConflict());

        // Status history recorded (COMPLETED -> REVERSED)
        mockMvc.perform(get("/api/transfers/" + origId + "/history")
                        .header("Authorization", aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].toStatus").value("COMPLETED"))
                .andExpect(jsonPath("$[1].fromStatus").value("COMPLETED"))
                .andExpect(jsonPath("$[1].toStatus").value("REVERSED"));

        // Audit log contains TRANSFER_REVERSED
        assertTrue(auditLogRepository.search(
                compliance.getId(), AuditAction.TRANSFER_REVERSED, "TRANSFER",
                String.valueOf(origId), null, org.springframework.data.domain.PageRequest.of(0, 5)
        ).hasContent());
    }

    @Test
    @DisplayName("Controlled administrative adjustment posts double-entry ledger records and enforces ADMIN role")
    void adminAdjustmentCreatesBalancedLedgerEntries() throws Exception {
        AdjustmentRequest creditAdj = new AdjustmentRequest(
                aliceWallet.getId(),
                AdjustmentRequest.AdjustmentDirection.CREDIT,
                new BigDecimal("200.0000"),
                "USD",
                "Promotional fee rebate",
                "adj-credit-1"
        );

        // Non-admin rejected
        mockMvc.perform(post("/api/admin/adjustments")
                        .header("Authorization", complianceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(creditAdj)))
                .andExpect(status().isForbidden());

        // Admin succeeds
        String adjJson = mockMvc.perform(post("/api/admin/adjustments")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(creditAdj)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transferType").value("ADJUSTMENT"))
                .andExpect(jsonPath("$.amount").value(200.0))
                .andReturn().getResponse().getContentAsString();
        Long adjId = objectMapper.readTree(adjJson).get("id").asLong();

        assertEquals(2, ledgerEntryRepository.findByTransferId(adjId).size());
        assertEquals(0, new BigDecimal("200.0000").compareTo(walletRepository.findById(aliceWallet.getId()).orElseThrow().getBalance()));
        assertEquals(0, new BigDecimal("200.0000").compareTo(ledgerEntryRepository.calculateWalletLedgerBalance(aliceWallet.getId())));
    }

    @Test
    @DisplayName("TransferStatus state machine rejects invalid lifecycle transitions")
    void invalidLifecycleTransitionsRejected() {
        assertTrue(TransferStatus.PENDING.canTransitionTo(TransferStatus.COMPLETED));
        assertTrue(TransferStatus.PENDING.canTransitionTo(TransferStatus.FLAGGED));
        assertTrue(TransferStatus.FLAGGED.canTransitionTo(TransferStatus.COMPLETED));
        assertTrue(TransferStatus.COMPLETED.canTransitionTo(TransferStatus.REVERSED));

        assertFalse(TransferStatus.COMPLETED.canTransitionTo(TransferStatus.PENDING));
        assertFalse(TransferStatus.COMPLETED.canTransitionTo(TransferStatus.FAILED));
        assertFalse(TransferStatus.REVERSED.canTransitionTo(TransferStatus.COMPLETED));
        assertFalse(TransferStatus.FAILED.canTransitionTo(TransferStatus.COMPLETED));
        assertFalse(TransferStatus.CANCELLED.canTransitionTo(TransferStatus.COMPLETED));

        Transfer completed = new Transfer(aliceWallet, bobWallet, new BigDecimal("10.0000"), "USD", TransferStatus.COMPLETED, "k-state");
        assertThrows(InvalidTransferStateException.class, () -> completed.transitionTo(TransferStatus.FAILED));
    }

    @Test
    @DisplayName("Simultaneous identical idempotency key requests debit sender only once")
    void simultaneousSameIdempotencyKeyDebitsOnce() throws Exception {
        fundWallet(aliceToken, aliceWallet.getId(), "500.0000", "fund-idem-race");

        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threads);
        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger errorCount = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    transferService.transfer(alice.getId(), new TransferRequest(
                            aliceWallet.getId(), bobWallet.getId(),
                            new BigDecimal("50.0000"), "USD", "race-same-key-1"
                    ));
                    successCount.incrementAndGet();
                } catch (Exception ex) {
                    errorCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(30, TimeUnit.SECONDS));
        executor.shutdown();

        assertEquals(threads, successCount.get(), "All identical idempotent retries should return the committed transfer");
        assertEquals(0, errorCount.get());
        assertEquals(0, new BigDecimal("450.0000").compareTo(walletRepository.findById(aliceWallet.getId()).orElseThrow().getBalance()));
        assertEquals(0, new BigDecimal("50.0000").compareTo(walletRepository.findById(bobWallet.getId()).orElseThrow().getBalance()));
    }

    @Test
    @DisplayName("Concurrent withdrawals cannot cause overdrafts under pessimistic locking")
    void concurrentOverdraftPrevented() throws Exception {
        fundWallet(aliceToken, aliceWallet.getId(), "100.0000", "fund-overdraft");

        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threads);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger insufficient = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            final int idx = i;
            executor.submit(() -> {
                try {
                    startLatch.await();
                    transferService.transfer(alice.getId(), new TransferRequest(
                            aliceWallet.getId(), bobWallet.getId(),
                            new BigDecimal("60.0000"), "USD", "overdraft-key-" + idx
                    ));
                    succeeded.incrementAndGet();
                } catch (InsufficientBalanceException ex) {
                    insufficient.incrementAndGet();
                } catch (Exception ex) {
                    fail("Unexpected exception: " + ex.getMessage());
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(30, TimeUnit.SECONDS));
        executor.shutdown();

        assertEquals(1, succeeded.get(), "Only 1 withdrawal of 60 should succeed from a 100 balance");
        assertEquals(threads - 1, insufficient.get(), "Remaining withdrawals must fail with InsufficientBalanceException");

        Wallet finalAlice = walletRepository.findById(aliceWallet.getId()).orElseThrow();
        Wallet finalBob = walletRepository.findById(bobWallet.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("40.0000").compareTo(finalAlice.getBalance()));
        assertEquals(0, new BigDecimal("60.0000").compareTo(finalBob.getBalance()));
        assertEquals(0, new BigDecimal("40.0000").compareTo(ledgerEntryRepository.calculateWalletLedgerBalance(aliceWallet.getId())));
        assertEquals(0, new BigDecimal("60.0000").compareTo(ledgerEntryRepository.calculateWalletLedgerBalance(bobWallet.getId())));
    }
}
