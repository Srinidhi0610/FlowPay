package com.wallet.service;

import com.wallet.entity.ReconciliationType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Optional scheduled reconciliation runner.
 * Disabled unless app.reconciliation.scheduling-enabled=true.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "app.reconciliation.scheduling-enabled", havingValue = "true")
public class ReconciliationScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationScheduler.class);

    private final ReconciliationService reconciliationService;

    public ReconciliationScheduler(ReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    @Scheduled(cron = "${app.reconciliation.cron:0 0 * * * *}")
    public void runScheduledReconciliation() {
        log.info("Starting scheduled financial reconciliation");
        reconciliationService.runReconciliation(ReconciliationType.SCHEDULED, null);
    }
}
