package com.wallet.service;

import com.wallet.config.FraudDetectionProperties;
import com.wallet.entity.FraudRiskLevel;
import com.wallet.entity.TransferType;
import com.wallet.entity.User;
import com.wallet.entity.Wallet;
import com.wallet.repository.TransferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FraudDetectionServiceTest {

    @Mock
    private TransferRepository transferRepository;

    private FraudDetectionProperties props;
    private FraudDetectionService service;
    private Wallet sender;
    private Wallet recipient;

    @BeforeEach
    void setUp() {
        props = new FraudDetectionProperties();
        service = new FraudDetectionService(transferRepository, props);

        User u1 = new User("Sender", "s@example.com", "hash");
        User u2 = new User("Recipient", "r@example.com", "hash");
        sender = new Wallet(u1, "USD", new BigDecimal("50000.0000"));
        sender.setId(1L);
        recipient = new Wallet(u2, "USD", new BigDecimal("100.0000"));
        recipient.setId(2L);
    }

    private void stubZeroHistory() {
        when(transferRepository.countRecentBySenderWallet(eq(1L), eq(TransferType.P2P), any())).thenReturn(0L);
        when(transferRepository.countRecentBySenderAndRecipient(eq(1L), eq(2L), eq(TransferType.P2P), any())).thenReturn(0L);
        when(transferRepository.sumRecentOutgoingBySenderWallet(eq(1L), eq(TransferType.P2P), any())).thenReturn(BigDecimal.ZERO);
        when(transferRepository.countRecentFailedBySenderWallet(eq(1L), any())).thenReturn(0L);
    }

    @Test
    @DisplayName("Normal small transfer scores 0 and is LOW risk")
    void lowRiskTransfer() {
        stubZeroHistory();
        FraudEvaluationResult res = service.evaluate(sender, recipient, new BigDecimal("50.0000"), Instant.now());
        assertEquals(0, res.riskScore());
        assertEquals(FraudRiskLevel.LOW, res.riskLevel());
        assertFalse(res.shouldFlag());
        assertTrue(res.triggeredRules().isEmpty());
    }

    @Test
    @DisplayName("Large amount triggers LARGE_AMOUNT rule and flags transaction")
    void largeAmountRule() {
        stubZeroHistory();
        FraudEvaluationResult res = service.evaluate(sender, recipient, new BigDecimal("12000.0000"), Instant.now());
        assertEquals(45, res.riskScore());
        assertEquals(FraudRiskLevel.MEDIUM, res.riskLevel());
        assertTrue(res.shouldFlag());
        assertTrue(res.triggeredRules().contains(FraudDetectionService.RULE_LARGE_AMOUNT));
    }

    @Test
    @DisplayName("Combined large amount + daily limit triggers HIGH risk")
    void combinedRulesProduceHighRisk() {
        when(transferRepository.countRecentBySenderWallet(eq(1L), eq(TransferType.P2P), any())).thenReturn(6L);
        when(transferRepository.countRecentBySenderAndRecipient(eq(1L), eq(2L), eq(TransferType.P2P), any())).thenReturn(4L);
        when(transferRepository.sumRecentOutgoingBySenderWallet(eq(1L), eq(TransferType.P2P), any())).thenReturn(new BigDecimal("20000.0000"));
        when(transferRepository.countRecentFailedBySenderWallet(eq(1L), any())).thenReturn(3L);

        FraudEvaluationResult res = service.evaluate(sender, recipient, new BigDecimal("10000.0000"), Instant.now());
        assertEquals(FraudRiskLevel.HIGH, res.riskLevel());
        assertTrue(res.shouldFlag());
        assertEquals(6, res.triggeredRules().size());
        assertEquals(200, res.riskScore());
    }
}
