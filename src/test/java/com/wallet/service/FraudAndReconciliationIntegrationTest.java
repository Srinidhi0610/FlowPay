package com.wallet.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wallet.dto.DemoDepositRequest;
import com.wallet.dto.FraudDecisionRequest;
import com.wallet.dto.ResolveDiscrepancyRequest;
import com.wallet.dto.TransferRequest;
import com.wallet.entity.*;
import com.wallet.repository.*;
import com.wallet.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests for Phase 5 (Fraud Detection & Review Workflow)
 * and Phase 6 (Automated Financial Reconciliation).
 * Runs on H2 in PostgreSQL compatibility mode.
 */
@SpringBootTest
@AutoConfigureMockMvc
class FraudAndReconciliationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private FraudCaseRepository fraudCaseRepository;

    @Autowired
    private ReconciliationDiscrepancyRepository discrepancyRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private ReconciliationService reconciliationService;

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

        alice = userRepository.save(new User("Alice", "alice.f@example.com", passwordEncoder.encode("Password123!"), Role.CUSTOMER));
        bob = userRepository.save(new User("Bob", "bob.f@example.com", passwordEncoder.encode("Password123!"), Role.CUSTOMER));
        admin = userRepository.save(new User("Admin", "admin.f@example.com", passwordEncoder.encode("Password123!"), Role.ADMIN));
        compliance = userRepository.save(new User("Compliance", "comp.f@example.com", passwordEncoder.encode("Password123!"), Role.COMPLIANCE_ANALYST));
        auditor = userRepository.save(new User("Auditor", "aud.f@example.com", passwordEncoder.encode("Password123!"), Role.AUDITOR));

        aliceToken = "Bearer " + jwtService.generateToken(alice);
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
    @DisplayName("Large transfer is flagged with NO funds moved until compliance approves")
    void flaggedTransferHoldsFundsUntilApproved() throws Exception {
        fundWallet(aliceToken, aliceWallet.getId(), "20000.0000", "fund-flag-1");

        // Trigger LARGE_AMOUNT threshold (10,000.0000)
        TransferRequest largeTx = new TransferRequest(
                aliceWallet.getId(), bobWallet.getId(), new BigDecimal("12000.0000"), "USD", "tx-large-1");

        String txJson = mockMvc.perform(post("/api/transfers")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(largeTx)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FLAGGED"))
                .andReturn().getResponse().getContentAsString();
        Long transferId = objectMapper.readTree(txJson).get("id").asLong();

        // Idempotent retry returns the same FLAGGED transfer
        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(largeTx)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(transferId))
                .andExpect(jsonPath("$.status").value("FLAGGED"));

        // CRITICAL: No ledger entries posted and no balances modified while FLAGGED
        assertEquals(0, ledgerEntryRepository.findByTransferId(transferId).size());
        assertEquals(0, new BigDecimal("20000.0000").compareTo(walletRepository.findById(aliceWallet.getId()).orElseThrow().getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(walletRepository.findById(bobWallet.getId()).orElseThrow().getBalance()));

        FraudCase fc = fraudCaseRepository.findByTransferId(transferId).orElseThrow();

        // RBAC: CUSTOMER denied; AUDITOR can read only, cannot approve
        mockMvc.perform(get("/api/compliance/fraud-cases").header("Authorization", aliceToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/compliance/fraud-cases/" + fc.getId()).header("Authorization", auditorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("OPEN"));
        mockMvc.perform(post("/api/compliance/fraud-cases/" + fc.getId() + "/approve")
                        .header("Authorization", auditorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new FraudDecisionRequest("Auditor cannot approve"))))
                .andExpect(status().isForbidden());

        // COMPLIANCE_ANALYST approves -> settles atomically with 2 ledger entries
        mockMvc.perform(post("/api/compliance/fraud-cases/" + fc.getId() + "/approve")
                        .header("Authorization", complianceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new FraudDecisionRequest("Verified invoice"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("APPROVED"))
                .andExpect(jsonPath("$.transferStatus").value("COMPLETED"));

        assertEquals(2, ledgerEntryRepository.findByTransferId(transferId).size());
        assertEquals(0, new BigDecimal("8000.0000").compareTo(walletRepository.findById(aliceWallet.getId()).orElseThrow().getBalance()));
        assertEquals(0, new BigDecimal("12000.0000").compareTo(walletRepository.findById(bobWallet.getId()).orElseThrow().getBalance()));

        // Double-approval blocked
        mockMvc.perform(post("/api/compliance/fraud-cases/" + fc.getId() + "/approve")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new FraudDecisionRequest("Duplicate approval"))))
                .andExpect(status().isConflict());

        assertTrue(auditLogRepository.search(compliance.getId(), AuditAction.FRAUD_CASE_APPROVED, "FRAUD_CASE",
                String.valueOf(fc.getId()), null, org.springframework.data.domain.PageRequest.of(0, 5)).hasContent());
    }

    @Test
    @DisplayName("Rejecting a flagged transfer marks it FAILED with zero ledger postings")
    void rejectedFlaggedTransferMovesNoFunds() throws Exception {
        fundWallet(aliceToken, aliceWallet.getId(), "15000.0000", "fund-rej-1");

        String txJson = mockMvc.perform(post("/api/transfers")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransferRequest(
                                aliceWallet.getId(), bobWallet.getId(), new BigDecimal("11000.0000"), "USD", "tx-rej-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FLAGGED"))
                .andReturn().getResponse().getContentAsString();
        Long transferId = objectMapper.readTree(txJson).get("id").asLong();
        FraudCase fc = fraudCaseRepository.findByTransferId(transferId).orElseThrow();

        mockMvc.perform(post("/api/compliance/fraud-cases/" + fc.getId() + "/reject")
                        .header("Authorization", complianceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new FraudDecisionRequest("Suspicious destination"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("REJECTED"))
                .andExpect(jsonPath("$.transferStatus").value("FAILED"));

        assertEquals(0, ledgerEntryRepository.findByTransferId(transferId).size());
        assertEquals(0, new BigDecimal("15000.0000").compareTo(walletRepository.findById(aliceWallet.getId()).orElseThrow().getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(walletRepository.findById(bobWallet.getId()).orElseThrow().getBalance()));
    }

    @Test
    @DisplayName("Clean system passes reconciliation with 0 discrepancies and respects RBAC")
    void cleanSystemReconciliationAndRbac() throws Exception {
        fundWallet(aliceToken, aliceWallet.getId(), "500.0000", "fund-rec-1");
        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransferRequest(
                                aliceWallet.getId(), bobWallet.getId(), new BigDecimal("100.0000"), "USD", "tx-rec-1"))))
                .andExpect(status().isOk());

        // Non-admin cannot trigger manual reconciliation
        mockMvc.perform(post("/api/admin/reconciliation/run").header("Authorization", complianceToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/reconciliation/run").header("Authorization", auditorToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/reconciliation/run").header("Authorization", aliceToken))
                .andExpect(status().isForbidden());

        // Admin triggers clean reconciliation
        mockMvc.perform(post("/api/admin/reconciliation/run").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executionStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.reconciliationType").value("MANUAL"))
                .andExpect(jsonPath("$.discrepancyCount").value(0));

        // Auditor can read latest report and history; CUSTOMER cannot
        mockMvc.perform(get("/api/audit/reconciliation/latest").header("Authorization", auditorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.discrepancyCount").value(0));
        mockMvc.perform(get("/api/audit/reconciliation/runs").header("Authorization", auditorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)));
        mockMvc.perform(get("/api/audit/reconciliation/latest").header("Authorization", aliceToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Reconciliation detects wallet balance mismatch without auto-mutating balance and supports admin resolution")
    void reconciliationDetectsAndResolvesMismatch() throws Exception {
        fundWallet(aliceToken, aliceWallet.getId(), "500.0000", "fund-mis-1");

        // Simulate external corruption directly in DB (bypassing ledger)
        jdbcTemplate.update("UPDATE wallets SET balance = 999.0000 WHERE id = ?", aliceWallet.getId());

        mockMvc.perform(post("/api/admin/reconciliation/run").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.discrepancyCount").value(greaterThanOrEqualTo(1)));

        // Balance must NOT be auto-modified by reconciliation
        assertEquals(0, new BigDecimal("999.0000").compareTo(walletRepository.findById(aliceWallet.getId()).orElseThrow().getBalance()));

        ReconciliationDiscrepancy disc = discrepancyRepository.findAll().stream()
                .filter(d -> "WALLET_BALANCE_MISMATCH".equals(d.getDiscrepancyType()))
                .findFirst()
                .orElseThrow();
        assertEquals(DiscrepancySeverity.CRITICAL, disc.getSeverity());
        assertEquals(0, new BigDecimal("500.0000").compareTo(disc.getExpectedAmount()));
        assertEquals(0, new BigDecimal("999.0000").compareTo(disc.getActualAmount()));
        assertEquals(0, new BigDecimal("499.0000").compareTo(disc.getDifferenceAmount()));

        // Admin marks discrepancy as RESOLVED
        mockMvc.perform(patch("/api/admin/reconciliation/discrepancies/" + disc.getId())
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ResolveDiscrepancyRequest(
                                DiscrepancyResolutionStatus.RESOLVED, "Investigated simulated DB drift"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolutionStatus").value("RESOLVED"))
                .andExpect(jsonPath("$.resolvedByUserId").value(admin.getId()));
    }

    @Test
    @DisplayName("Scheduled reconciliation type records cleanly without overlapping")
    void scheduledReconciliationRunsCleanly() {
        var res = reconciliationService.runReconciliation(ReconciliationType.SCHEDULED, null);
        assertEquals(ReconciliationType.SCHEDULED, res.reconciliationType());
        assertEquals(ReconciliationStatus.COMPLETED, res.executionStatus());
    }
}
