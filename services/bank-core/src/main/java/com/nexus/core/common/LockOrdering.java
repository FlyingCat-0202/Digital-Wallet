package com.nexus.core.common;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class LockOrdering {

    private static final int SHARD_COUNT = 16;

    private LockOrdering() {
    }

    /**
     * Sorts distinct UUIDs in PostgreSQL-compatible unsigned lexicographical string order
     * so concurrent transactions always acquire row locks in identical order.
     */
    public static List<UUID> sortUnique(Collection<UUID> accountIds) {
        return accountIds.stream()
                .distinct()
                .sorted(Comparator.comparing(UUID::toString))
                .toList();
    }

    /**
     * Maps an order UUID deterministically to one of 16 clearing shards (0..15).
     */
    public static int shardForOrder(UUID orderId) {
        return Math.floorMod(orderId.hashCode(), SHARD_COUNT);
    }
}
