package com.wallet.service;

import com.wallet.dto.DemoDepositRequest;
import com.wallet.exception.FeatureDisabledException;
import com.wallet.repository.LedgerEntryRepository;
import com.wallet.repository.TransferRepository;
import com.wallet.repository.UserRepository;
import com.wallet.repository.WalletRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class WalletDemoDepositGuardTest {

    @Test
    @DisplayName("Demo deposit is blocked when feature flag is disabled")
    void demoDepositBlockedWhenDisabled() {
        WalletService service = new WalletService(
                mock(WalletRepository.class),
                mock(UserRepository.class),
                mock(TransferRepository.class),
                mock(LedgerEntryRepository.class),
                null,
                new MockEnvironment(),
                false
        );

        assertThrows(FeatureDisabledException.class, () ->
                service.depositDemoFunds(1L, 10L, new DemoDepositRequest(new BigDecimal("10.00"), "k1")));
    }

    @Test
    @DisplayName("Demo deposit is always blocked when prod profile is active")
    void demoDepositBlockedInProdProfile() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");

        WalletService service = new WalletService(
                mock(WalletRepository.class),
                mock(UserRepository.class),
                mock(TransferRepository.class),
                mock(LedgerEntryRepository.class),
                null,
                prodEnv,
                true
        );

        assertThrows(FeatureDisabledException.class, () ->
                service.depositDemoFunds(1L, 10L, new DemoDepositRequest(new BigDecimal("10.00"), "k1")));
    }
}
