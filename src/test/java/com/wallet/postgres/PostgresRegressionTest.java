package com.wallet.postgres;

import com.wallet.dto.*;
import com.wallet.entity.*;
import com.wallet.exception.*;
import com.wallet.repository.*;
import com.wallet.security.JwtService;
import com.wallet.service.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Runs every Flyway migration and the serious regressions against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
class PostgresRegressionTest {

    private static final EmbeddedPostgres POSTGRES = start();

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.locations", () -> "classpath:db/migration,classpath:db/vendor/postgresql");
        registry.add("app.fraud.repeated-recipient-count", () -> "1000");
    }

    @Autowired private UserRepository users;
    @Autowired private WalletRepository wallets;
    @Autowired private LedgerEntryRepository ledger;
    @Autowired private FraudCaseRepository cases;
    @Autowired private WalletService walletService;
    @Autowired private TransferService transferService;
    @Autowired private FraudCaseService fraudCaseService;
    @Autowired private AdminService adminService;
    @Autowired private AuthService authService;
    @Autowired private ReconciliationService reconciliationService;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder encoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mvc;

    private User user(Role role) {
        return users.save(new User("Test User", UUID.randomUUID() + "@example.com", encoder.encode("Password123!"), role));
    }

    private Long wallet(User owner) {
        return walletService.createWallet(owner.getId(), new CreateWalletRequest("USD")).id();
    }

    private void deposit(User owner, Long wallet, String amount) {
        walletService.depositDemoFunds(owner.getId(), wallet,
                new DemoDepositRequest(new BigDecimal(amount), UUID.randomUUID().toString()));
    }

    private TransferRequest send(Long from, Long to, String amount) {
        return new TransferRequest(from, to, new BigDecimal(amount), "USD", UUID.randomUUID().toString());
    }

    private void balance(String expected, Long wallet) {
        assertEquals(0, new BigDecimal(expected).compareTo(wallets.findById(wallet).orElseThrow().getBalance()),
                () -> "balance was " + wallets.findById(wallet).orElseThrow().getBalance());
    }

    private void together(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Object>> results = new ArrayList<>();
            for (Callable<Object> task : tasks) {
                results.add(pool.submit(() -> {
                    go.await();
                    return task.call();
                }));
            }
            go.countDown();
            for (Future<Object> result : results) {
                result.get(25, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentDepositsAdjustmentsAndTransfersNeverLoseMoney() throws Exception {
        User alice = user(Role.CUSTOMER);
        User bob = user(Role.CUSTOMER);
        User admin = user(Role.ADMIN);
        Long a = wallet(alice);
        Long b = wallet(bob);
        deposit(alice, a, "1000");

        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            tasks.add(() -> { deposit(alice, a, "50"); return null; });
            tasks.add(() -> transferService.transfer(alice.getId(), send(a, b, "10")));
            tasks.add(() -> transferService.createAdjustment(admin.getId(), new AdjustmentRequest(
                    a, AdjustmentRequest.AdjustmentDirection.CREDIT, new BigDecimal("5"), "USD",
                    "Concurrency test adjustment", UUID.randomUUID().toString())));
        }
        together(tasks);

        balance("1360", a); // 1000 + 8*50 - 8*10 + 8*5
        balance("80", b);
        assertEquals(0, reconciliationService.runReconciliation(ReconciliationType.MANUAL, null).discrepancyCount());
    }

    @Test
    void ledgerSearchWorksWithoutDates() {
        User alice = user(Role.CUSTOMER);
        Long a = wallet(alice);
        deposit(alice, a, "25");
        assertEquals(1, ledger.searchByWallet(a, null, null, null, null, PageRequest.of(0, 20)).getTotalElements());
        assertEquals(0, ledger.searchByWallet(a, null, null, java.time.Instant.now().plusSeconds(60), null,
                PageRequest.of(0, 20)).getTotalElements());
    }

    @Test
    void treasuryAddressCannotBeRegisteredOrUsedToLogIn() {
        assertThrows(IllegalArgumentException.class, () -> authService.register(
                new RegisterRequest("Mallory", " Demo.Faucet@System.local ", "Password123!")));
        User alice = user(Role.CUSTOMER);
        deposit(alice, wallet(alice), "1");
        assertTrue(users.findByEmail(WalletService.DEMO_FAUCET_EMAIL).orElseThrow().isSystemAccount());
        assertThrows(InvalidCredentialsException.class, () -> authService.login(
                new LoginRequest(WalletService.DEMO_FAUCET_EMAIL, "!disabled")));
    }

    @Test
    void staffCannotActOnTheirOwnMoney() {
        User analyst = user(Role.COMPLIANCE_ANALYST);
        User bob = user(Role.CUSTOMER);
        User admin = user(Role.ADMIN);
        Long a = wallet(analyst);
        Long b = wallet(bob);
        deposit(analyst, a, "20000");
        TransferResponse small = transferService.transfer(analyst.getId(), send(a, b, "5"));
        transferService.transfer(analyst.getId(), send(a, b, "15000"));
        Long caseId = cases.findAll().stream()
                .filter(c -> c.getReviewStatus() == FraudReviewStatus.OPEN).findFirst().orElseThrow().getId();

        assertThrows(UnauthorizedAccessException.class, () -> fraudCaseService.approveCase(
                analyst.getId(), caseId, new FraudDecisionRequest("Approving my own transfer")));
        assertThrows(UnauthorizedAccessException.class, () -> transferService.reverseTransfer(
                analyst.getId(), small.id(), new ReversalRequest("Reversing my own transfer")));
        Long own = wallet(admin);
        assertThrows(UnauthorizedAccessException.class, () -> transferService.createAdjustment(admin.getId(),
                new AdjustmentRequest(own, AdjustmentRequest.AdjustmentDirection.CREDIT,
                        new BigDecimal("5"), "USD", "Paying myself", UUID.randomUUID().toString())));
        balance("0", own);

        fraudCaseService.approveCase(admin.getId(), caseId, new FraudDecisionRequest("Independent review"));
        balance("15005", b);
    }

    @Test
    void demotionAndLogoutTakeEffectImmediately() throws Exception {
        User root = user(Role.ADMIN);
        User admin = user(Role.ADMIN);
        String old = "Bearer " + jwtService.generateToken(admin);
        mvc.perform(get("/api/admin/users").header("Authorization", old)).andExpect(status().isOk());
        adminService.updateUserRole(root.getId(), admin.getId(), Role.CUSTOMER);
        mvc.perform(get("/api/admin/users").header("Authorization", old)).andExpect(status().isUnauthorized());

        String fresh = "Bearer " + jwtService.generateToken(users.findById(admin.getId()).orElseThrow());
        mvc.perform(get("/api/admin/users").header("Authorization", fresh)).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").header("Authorization", fresh)).andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").header("Authorization", fresh)).andExpect(status().isUnauthorized());
    }

    @Test
    void manyLoginsAtOnceDoNotStallAndGuessingIsLimited() throws Exception {
        User alice = user(Role.CUSTOMER);
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            tasks.add(() -> authService.login(new LoginRequest(alice.getEmail(), "Password123!")));
        }
        together(tasks);

        for (int i = 0; i < 5; i++) {
            assertThrows(InvalidCredentialsException.class,
                    () -> authService.login(new LoginRequest(alice.getEmail(), "wrong-password")));
        }
        assertThrows(TooManyLoginAttemptsException.class,
                () -> authService.login(new LoginRequest(alice.getEmail(), "Password123!")));
    }

    @Test
    void immutableTablesRejectTruncate() {
        for (String table : List.of("ledger_entries", "transfer_status_history", "audit_logs")) {
            assertThrows(org.springframework.dao.DataAccessException.class, () -> jdbc.execute("TRUNCATE " + table));
        }
    }

    @Test
    void malformedRequestsAreClientErrors() throws Exception {
        String token = "Bearer " + jwtService.generateToken(user(Role.CUSTOMER));
        mvc.perform(get("/api/wallets/abc").header("Authorization", token)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/nothing-here").header("Authorization", token)).andExpect(status().isNotFound());
        mvc.perform(post("/api/auth/login").contentType("application/json").content("{bad"))
                .andExpect(status().isBadRequest());
    }
}
