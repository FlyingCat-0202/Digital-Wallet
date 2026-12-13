package com.nexus.core.risk.api;

import java.util.UUID;

public interface RiskLimitPort {

    void initializeDefaultLimits(UUID accountId);

    long getRemainingDailyLimitVnd(UUID accountId);
}
