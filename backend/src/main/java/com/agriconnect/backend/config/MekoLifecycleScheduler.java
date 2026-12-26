package com.agriconnect.backend.config;

import com.agriconnect.backend.service.MekoArtifactLifecycleService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.meko.lifecycle.reconcile-enabled", havingValue = "true")
public class MekoLifecycleScheduler {

    private static final Logger log = LoggerFactory.getLogger(MekoLifecycleScheduler.class);
    private final MekoArtifactLifecycleService lifecycleService;

    public MekoLifecycleScheduler(MekoArtifactLifecycleService lifecycleService) {
        this.lifecycleService = lifecycleService;
    }

    @Scheduled(fixedDelayString = "${app.meko.lifecycle.reconcile-interval-ms:900000}", initialDelay = 120000)
    public void runReconciliationSweep() {
        try {
            var report = lifecycleService.reconcileAndExpireStaleArtifacts(false);
            if (report.markedExpiredCount() > 0
                    || report.confirmedDeletedCount() > 0
                    || report.failedDeleteCount() > 0) {
                log.info("Meko lifecycle sweep: marked={}, deleted={}, failed={}, purgedPrefs={}, purgedTopics={}",
                        report.markedExpiredCount(),
                        report.confirmedDeletedCount(),
                        report.failedDeleteCount(),
                        report.purgedPreferencesCount(),
                        report.purgedSearchTopicRowsCount());
            }
        } catch (Exception ex) {
            log.warn("Meko lifecycle reconciliation sweep skipped: {}", ex.getMessage());
        }
    }
}
