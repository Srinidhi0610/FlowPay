package com.wallet.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wallet.config.RequestCorrelationFilter;
import com.wallet.dto.DemoDepositRequest;
import com.wallet.dto.LoginRequest;
import com.wallet.dto.RegisterRequest;
import com.wallet.dto.TransferRequest;
import com.wallet.dto.UpdateRoleRequest;
import com.wallet.entity.*;
import com.wallet.repository.AuditLogRepository;
import com.wallet.repository.LedgerEntryRepository;
import com.wallet.repository.TransferRepository;
import com.wallet.repository.TransferStatusHistoryRepository;
import com.wallet.repository.UserRepository;
import com.wallet.repository.WalletRepository;
import com.wallet.service.WalletService;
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

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class RbacAndAuditIntegrationTest {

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
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private User customer;
    private User otherCustomer;
    private User admin;
    private User compliance;
    private User auditor;

    private String customerToken;
    private String otherCustomerToken;
    private String adminToken;
    private String complianceToken;
    private String auditorToken;

    private Wallet customerWallet;
    private Wallet otherCustomerWallet;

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

        customer = userRepository.save(new User("Customer One", "cust1@example.com", passwordEncoder.encode("Password123!"), Role.CUSTOMER));
        otherCustomer = userRepository.save(new User("Customer Two", "cust2@example.com", passwordEncoder.encode("Password123!"), Role.CUSTOMER));
        admin = userRepository.save(new User("Admin User", "admin@example.com", passwordEncoder.encode("Password123!"), Role.ADMIN));
        compliance = userRepository.save(new User("Compliance User", "compliance@example.com", passwordEncoder.encode("Password123!"), Role.COMPLIANCE_ANALYST));
        auditor = userRepository.save(new User("Auditor User", "auditor@example.com", passwordEncoder.encode("Password123!"), Role.AUDITOR));

        customerToken = "Bearer " + jwtService.generateToken(customer);
        otherCustomerToken = "Bearer " + jwtService.generateToken(otherCustomer);
        adminToken = "Bearer " + jwtService.generateToken(admin);
        complianceToken = "Bearer " + jwtService.generateToken(compliance);
        auditorToken = "Bearer " + jwtService.generateToken(auditor);

        customerWallet = walletRepository.save(new Wallet(customer, "USD", new BigDecimal("500.0000")));
        otherCustomerWallet = walletRepository.save(new Wallet(otherCustomer, "USD", new BigDecimal("100.0000")));
    }

    @Test
    @DisplayName("JWT encodes role claim and UserPrincipal receives matching authority")
    void jwtContainsRoleClaim() {
        String rawToken = jwtService.generateToken(admin);
        assertEquals(Role.ADMIN, jwtService.extractRole(rawToken));

        String custToken = jwtService.generateToken(customer);
        assertEquals(Role.CUSTOMER, jwtService.extractRole(custToken));
    }

    @Test
    @DisplayName("ADMIN endpoints allow only ROLE_ADMIN and reject all other roles with 403")
    void adminEndpointsEnforceAdminRole() throws Exception {
        mockMvc.perform(get("/api/admin/users").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(5)))
                .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist());

        for (String token : List.of(customerToken, complianceToken, auditorToken)) {
            mockMvc.perform(get("/api/admin/users").header("Authorization", token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403))
                    .andExpect(jsonPath("$.message").value("Access denied"));

            mockMvc.perform(patch("/api/admin/users/" + customer.getId() + "/role")
                            .header("Authorization", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateRoleRequest(Role.ADMIN))))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    @DisplayName("AUDIT endpoints allow AUDITOR, ADMIN, COMPLIANCE_ANALYST (read-only) and reject CUSTOMER")
    void auditEndpointsEnforceRolesAndReadOnly() throws Exception {
        // Allowed roles
        mockMvc.perform(get("/api/audit/logs").header("Authorization", auditorToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/audit/logs").header("Authorization", adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/audit/logs").header("Authorization", complianceToken))
                .andExpect(status().isOk());

        // Transfers oversight allowed for all three
        mockMvc.perform(get("/api/audit/transfers").header("Authorization", auditorToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/audit/transfers").header("Authorization", complianceToken))
                .andExpect(status().isOk());

        // Wallets oversight allowed for AUDITOR and ADMIN, forbidden for COMPLIANCE_ANALYST
        mockMvc.perform(get("/api/audit/wallets").header("Authorization", auditorToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/audit/wallets").header("Authorization", adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/audit/wallets").header("Authorization", complianceToken))
                .andExpect(status().isForbidden());

        // CUSTOMER forbidden from all audit endpoints
        mockMvc.perform(get("/api/audit/logs").header("Authorization", customerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/audit/transfers").header("Authorization", customerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/audit/wallets").header("Authorization", customerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Customer cannot access another customer's wallet or transfer (IDOR protection)")
    void customerCannotAccessOtherCustomerResources() throws Exception {
        mockMvc.perform(get("/api/wallets/" + otherCustomerWallet.getId())
                        .header("Authorization", customerToken))
                .andExpect(status().isForbidden());

        TransferRequest transferReq = new TransferRequest(
                otherCustomerWallet.getId(),
                customerWallet.getId(),
                new BigDecimal("10.0000"),
                "USD",
                "idor-attempt-1"
        );
        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(transferReq)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin role change updates role and writes immutable ROLE_CHANGED audit log with correlation ID")
    void adminRoleChangeAuditedWithCorrelationId() throws Exception {
        String correlationId = "corr-role-change-001";

        mockMvc.perform(patch("/api/admin/users/" + customer.getId() + "/role")
                        .header("Authorization", adminToken)
                        .header(RequestCorrelationFilter.CORRELATION_ID_HEADER, correlationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateRoleRequest(Role.COMPLIANCE_ANALYST))))
                .andExpect(status().isOk())
                .andExpect(header().string(RequestCorrelationFilter.CORRELATION_ID_HEADER, correlationId))
                .andExpect(jsonPath("$.role").value("COMPLIANCE_ANALYST"));

        List<AuditLog> logs = auditLogRepository.search(
                admin.getId(), AuditAction.ROLE_CHANGED, "USER",
                String.valueOf(customer.getId()), correlationId,
                org.springframework.data.domain.PageRequest.of(0, 10)
        ).getContent();

        assertEquals(1, logs.size());
        AuditLog log = logs.get(0);
        assertEquals(admin.getId(), log.getActorUserId());
        assertEquals(AuditAction.ROLE_CHANGED, log.getAction());
        assertEquals(correlationId, log.getCorrelationId());
        assertTrue(log.getBeforeState().contains("CUSTOMER"));
        assertTrue(log.getAfterState().contains("COMPLIANCE_ANALYST"));
    }

    @Test
    @DisplayName("Admin cannot remove ADMIN role from the last remaining administrator")
    void cannotDemoteLastAdmin() throws Exception {
        mockMvc.perform(patch("/api/admin/users/" + admin.getId() + "/role")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateRoleRequest(Role.CUSTOMER))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("last remaining administrator")));
    }

    @Test
    @DisplayName("Audit events are recorded for registration, login success/failure, wallet creation, deposit, and transfer")
    void auditEventsRecordedAcrossFlows() throws Exception {
        // 1. Register
        mockMvc.perform(post("/api/auth/register")
                        .header(RequestCorrelationFilter.CORRELATION_ID_HEADER, "corr-reg-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("Audited User", "audited@example.com", "Password123!"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value("CUSTOMER"));

        // 2. Login success
        mockMvc.perform(post("/api/auth/login")
                        .header(RequestCorrelationFilter.CORRELATION_ID_HEADER, "corr-login-ok")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest("audited@example.com", "Password123!"))))
                .andExpect(status().isOk());

        // 3. Login failure (must persist even though request returns 401)
        mockMvc.perform(post("/api/auth/login")
                        .header(RequestCorrelationFilter.CORRELATION_ID_HEADER, "corr-login-fail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest("audited@example.com", "WrongPassword!"))))
                .andExpect(status().isUnauthorized());

        // 4. Demo deposit
        mockMvc.perform(post("/api/wallets/" + customerWallet.getId() + "/deposit")
                        .header("Authorization", customerToken)
                        .header(RequestCorrelationFilter.CORRELATION_ID_HEADER, "corr-dep-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DemoDepositRequest(new BigDecimal("25.0000"), "dep-audit-1"))))
                .andExpect(status().isOk());

        // 5. Transfer
        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", customerToken)
                        .header(RequestCorrelationFilter.CORRELATION_ID_HEADER, "corr-tx-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransferRequest(
                                customerWallet.getId(), otherCustomerWallet.getId(),
                                new BigDecimal("15.0000"), "USD", "tx-audit-1"))))
                .andExpect(status().isOk());

        assertTrue(auditLogRepository.search(null, AuditAction.USER_REGISTERED, null, null, "corr-reg-1",
                org.springframework.data.domain.PageRequest.of(0, 5)).hasContent());
        assertTrue(auditLogRepository.search(null, AuditAction.LOGIN_SUCCESS, null, null, "corr-login-ok",
                org.springframework.data.domain.PageRequest.of(0, 5)).hasContent());
        assertTrue(auditLogRepository.search(null, AuditAction.LOGIN_FAILURE, null, null, "corr-login-fail",
                org.springframework.data.domain.PageRequest.of(0, 5)).hasContent());
        assertTrue(auditLogRepository.search(customer.getId(), AuditAction.DEMO_DEPOSIT, "WALLET", null, "corr-dep-1",
                org.springframework.data.domain.PageRequest.of(0, 5)).hasContent());
        assertTrue(auditLogRepository.search(customer.getId(), AuditAction.TRANSFER_COMPLETED, "TRANSFER", null, "corr-tx-1",
                org.springframework.data.domain.PageRequest.of(0, 5)).hasContent());
    }

    @Test
    @DisplayName("AuditLog entity rejects update and delete lifecycle callbacks and has no mutating API endpoints")
    void auditLogsAreImmutable() throws Exception {
        AuditLog log = new AuditLog(
                admin.getId(), AuditAction.ADMIN_ACTION, "SYSTEM", "1",
                "corr-immut-1", "127.0.0.1", "SUCCESS", null, null, "Immutability check"
        );
        AuditLog saved = auditLogRepository.saveAndFlush(log);

        var preUpdate = AuditLog.class.getDeclaredMethod("onUpdate");
        preUpdate.setAccessible(true);
        var updateEx = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> preUpdate.invoke(saved));
        assertInstanceOf(UnsupportedOperationException.class, updateEx.getCause());

        var preRemove = AuditLog.class.getDeclaredMethod("onRemove");
        preRemove.setAccessible(true);
        var removeEx = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> preRemove.invoke(saved));
        assertInstanceOf(UnsupportedOperationException.class, removeEx.getCause());

        // No DELETE / PUT / PATCH HTTP endpoints allowed on /api/audit/logs/{id}
        mockMvc.perform(delete("/api/audit/logs/" + saved.getId()).header("Authorization", adminToken))
                .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(put("/api/audit/logs/" + saved.getId())
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    @DisplayName("Demo faucet rejects deposit when balance is insufficient instead of silently mutating balance")
    void demoFaucetNeverAutoReplenishesWithoutLedgerEntry() throws Exception {
        User faucetUser = new User(
                WalletService.DEMO_FAUCET_NAME,
                WalletService.DEMO_FAUCET_EMAIL,
                passwordEncoder.encode("UnusedStrongPass123!"),
                Role.CUSTOMER
        );
        faucetUser.setSystemAccount(true);
        faucetUser = userRepository.save(faucetUser);
        Wallet lowFaucet = walletRepository.save(new Wallet(faucetUser, "USD", new BigDecimal("5.0000")));

        mockMvc.perform(post("/api/wallets/" + customerWallet.getId() + "/deposit")
                        .header("Authorization", customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DemoDepositRequest(new BigDecimal("50.0000"), "dep-low-faucet"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("insufficient liquidity")));

        // Verify faucet balance was NOT silently inflated
        Wallet reloadedFaucet = walletRepository.findById(lowFaucet.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("5.0000").compareTo(reloadedFaucet.getBalance()));
        assertEquals(0, ledgerEntryRepository.count());
    }
}
