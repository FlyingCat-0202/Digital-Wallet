package com.nexus.core.ledger.domain;

import com.nexus.core.common.CoreException;
import com.nexus.core.common.ErrorCode;

public enum HoldStatus {
    ACTIVE,
    CAPTURED,
    RELEASED,
    EXPIRED;

    public void assertCanTransitionTo(HoldStatus next) {
        if (this != ACTIVE || next == ACTIVE) {
            throw CoreException.conflict(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Invalid hold status transition: " + this + " -> " + next
            );
        }
    }
}
