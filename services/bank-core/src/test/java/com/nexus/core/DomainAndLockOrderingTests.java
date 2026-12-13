package com.nexus.core;

import com.nexus.core.common.CoreException;
import com.nexus.core.common.ErrorCode;
import com.nexus.core.common.LockOrdering;
import com.nexus.core.ledger.domain.HoldStatus;
import com.nexus.core.ledger.domain.InitiatedBy;
import com.nexus.core.ledger.domain.JournalCommand;
import com.nexus.core.ledger.domain.JournalReferenceType;
import com.nexus.core.ledger.domain.PostingLeg;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DomainAndLockOrderingTests {

    @Test
    void sortUniqueProducesIdenticalOrderRegardlessOfInputOrder() {
        UUID a = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID b = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
        UUID c = UUID.fromString("88888888-8888-8888-8888-888888888888");

        List<UUID> order1 = LockOrdering.sortUnique(List.of(b, a, c, a));
        List<UUID> order2 = LockOrdering.sortUnique(List.of(c, b, a));

        assertThat(order1).containsExactly(a, c, b);
        assertThat(order2).isEqualTo(order1);
    }

    @Test
    void shardForOrderAlwaysWithinZeroToFifteen() {
        for (int i = 0; i < 500; i++) {
            int shard = LockOrdering.shardForOrder(UUID.randomUUID());
            assertThat(shard).isBetween(0, 15);
        }
        assertThat(LockOrdering.shardForOrder(new UUID(Long.MIN_VALUE, 0L))).isBetween(0, 15);
    }

    @Test
    void postingLegEnforcesSignRules() {
        UUID accountId = UUID.randomUUID();
        assertThatThrownBy(() -> PostingLeg.debit(accountId, 0))
                .isInstanceOf(CoreException.class);
        assertThatThrownBy(() -> new PostingLeg(accountId, com.nexus.core.ledger.domain.EntryType.DEBIT, 100))
                .isInstanceOf(CoreException.class)
                .extracting(ex -> ((CoreException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNBALANCED_JOURNAL);
        assertThatThrownBy(() -> new PostingLeg(accountId, com.nexus.core.ledger.domain.EntryType.CREDIT, -100))
                .isInstanceOf(CoreException.class)
                .extracting(ex -> ((CoreException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNBALANCED_JOURNAL);
    }

    @Test
    void journalCommandRejectsUnbalancedOrSingleLegAndAcceptsThreeLegFeeJournal() {
        UUID casa = UUID.randomUUID();
        UUID napasShard = UUID.randomUUID();
        UUID feeShard = UUID.randomUUID();

        assertThatThrownBy(() -> new JournalCommand(
                JournalReferenceType.INTERNAL_TRANSFER,
                UUID.randomUUID(),
                "Single leg",
                InitiatedBy.USER_UI,
                List.of(PostingLeg.debit(casa, 1000))
        )).isInstanceOf(CoreException.class);

        assertThatThrownBy(() -> new JournalCommand(
                JournalReferenceType.INTERNAL_TRANSFER,
                UUID.randomUUID(),
                "Unbalanced",
                InitiatedBy.USER_UI,
                List.of(PostingLeg.debit(casa, 1000), PostingLeg.credit(napasShard, 900))
        )).isInstanceOf(CoreException.class)
                .extracting(ex -> ((CoreException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNBALANCED_JOURNAL);

        JournalCommand threeLeg = new JournalCommand(
                JournalReferenceType.NAPAS_OUT,
                UUID.randomUUID(),
                "Napas 12M + 2,200 VND fee",
                InitiatedBy.USER_UI,
                List.of(
                        PostingLeg.debit(casa, 12_002_200L),
                        PostingLeg.credit(napasShard, 12_000_000L),
                        PostingLeg.credit(feeShard, 2_200L)
                )
        );
        assertThat(threeLeg.legs()).hasSize(3);
    }

    @Test
    void holdStatusFiniteStateMachineAllowsOnlyActiveToTerminal() {
        HoldStatus.ACTIVE.assertCanTransitionTo(HoldStatus.CAPTURED);
        HoldStatus.ACTIVE.assertCanTransitionTo(HoldStatus.RELEASED);
        HoldStatus.ACTIVE.assertCanTransitionTo(HoldStatus.EXPIRED);

        assertThatThrownBy(() -> HoldStatus.CAPTURED.assertCanTransitionTo(HoldStatus.RELEASED))
                .isInstanceOf(CoreException.class)
                .extracting(ex -> ((CoreException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_STATE_TRANSITION);

        assertThatThrownBy(() -> HoldStatus.ACTIVE.assertCanTransitionTo(HoldStatus.ACTIVE))
                .isInstanceOf(CoreException.class);
    }
}
