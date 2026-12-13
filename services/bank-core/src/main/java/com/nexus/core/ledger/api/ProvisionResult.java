package com.nexus.core.ledger.api;

import com.nexus.core.ledger.domain.Account;

public record ProvisionResult(
        Account account,
        boolean alreadyExisted
) {
}
