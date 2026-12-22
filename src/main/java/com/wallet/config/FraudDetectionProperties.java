package com.wallet.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
@ConfigurationProperties(prefix = "app.fraud")
public class FraudDetectionProperties {

    private boolean enabled = true;
    private BigDecimal largeAmountThreshold = new BigDecimal("10000.0000");
    private int mediumRiskScoreThreshold = 40;
    private int highRiskScoreThreshold = 70;
    private int velocityWindowMinutes = 10;
    private int velocityMaxCount = 5;
    private int rapidSuccessionSeconds = 30;
    private int rapidSuccessionCount = 2;
    private int repeatedRecipientWindowMinutes = 60;
    private int repeatedRecipientCount = 3;
    private BigDecimal dailyLimitThreshold = new BigDecimal("25000.0000");
    private int failedAttemptsWindowMinutes = 60;
    private int failedAttemptsThreshold = 3;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public BigDecimal getLargeAmountThreshold() {
        return largeAmountThreshold;
    }

    public void setLargeAmountThreshold(BigDecimal largeAmountThreshold) {
        this.largeAmountThreshold = largeAmountThreshold;
    }

    public int getMediumRiskScoreThreshold() {
        return mediumRiskScoreThreshold;
    }

    public void setMediumRiskScoreThreshold(int mediumRiskScoreThreshold) {
        this.mediumRiskScoreThreshold = mediumRiskScoreThreshold;
    }

    public int getHighRiskScoreThreshold() {
        return highRiskScoreThreshold;
    }

    public void setHighRiskScoreThreshold(int highRiskScoreThreshold) {
        this.highRiskScoreThreshold = highRiskScoreThreshold;
    }

    public int getVelocityWindowMinutes() {
        return velocityWindowMinutes;
    }

    public void setVelocityWindowMinutes(int velocityWindowMinutes) {
        this.velocityWindowMinutes = velocityWindowMinutes;
    }

    public int getVelocityMaxCount() {
        return velocityMaxCount;
    }

    public void setVelocityMaxCount(int velocityMaxCount) {
        this.velocityMaxCount = velocityMaxCount;
    }

    public int getRapidSuccessionSeconds() {
        return rapidSuccessionSeconds;
    }

    public void setRapidSuccessionSeconds(int rapidSuccessionSeconds) {
        this.rapidSuccessionSeconds = rapidSuccessionSeconds;
    }

    public int getRapidSuccessionCount() {
        return rapidSuccessionCount;
    }

    public void setRapidSuccessionCount(int rapidSuccessionCount) {
        this.rapidSuccessionCount = rapidSuccessionCount;
    }

    public int getRepeatedRecipientWindowMinutes() {
        return repeatedRecipientWindowMinutes;
    }

    public void setRepeatedRecipientWindowMinutes(int repeatedRecipientWindowMinutes) {
        this.repeatedRecipientWindowMinutes = repeatedRecipientWindowMinutes;
    }

    public int getRepeatedRecipientCount() {
        return repeatedRecipientCount;
    }

    public void setRepeatedRecipientCount(int repeatedRecipientCount) {
        this.repeatedRecipientCount = repeatedRecipientCount;
    }

    public BigDecimal getDailyLimitThreshold() {
        return dailyLimitThreshold;
    }

    public void setDailyLimitThreshold(BigDecimal dailyLimitThreshold) {
        this.dailyLimitThreshold = dailyLimitThreshold;
    }

    public int getFailedAttemptsWindowMinutes() {
        return failedAttemptsWindowMinutes;
    }

    public void setFailedAttemptsWindowMinutes(int failedAttemptsWindowMinutes) {
        this.failedAttemptsWindowMinutes = failedAttemptsWindowMinutes;
    }

    public int getFailedAttemptsThreshold() {
        return failedAttemptsThreshold;
    }

    public void setFailedAttemptsThreshold(int failedAttemptsThreshold) {
        this.failedAttemptsThreshold = failedAttemptsThreshold;
    }
}
