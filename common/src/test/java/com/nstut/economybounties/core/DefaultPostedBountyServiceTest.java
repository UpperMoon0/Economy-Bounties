package com.nstut.economybounties.core;

import com.nstut.economybounties.api.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DefaultPostedBountyServiceTest {
    private static final NamespacedId KILL = NamespacedId.parse("economy_bounties:kill");

    @Test
    void listingsExpireJobsAtTheDeadlineBetweenMaintenanceTicks() {
        var creator = UUID.randomUUID();
        var player = UUID.randomUUID();
        var service = new DefaultPostedBountyService(AudienceProvider.NONE, registry(),
                new InMemoryPostedBountyStore(), new FakeEscrow());
        var draft = request(BountyAudience.publicAudience(), Duration.ofMinutes(5));
        var job = service.create(creator, draft, Instant.EPOCH).bounty();
        var deadline = job.expiresAt();
        assertEquals(1, service.listVisible(player, deadline.minusSeconds(1)).size());
        assertTrue(service.listVisible(player, deadline).isEmpty());
        assertEquals(PostedBountyStatus.EXPIRED, service.listCreatedBy(creator, deadline).get(0).status());
    }

    @Test
    void failedSaveAndReloadCannotOverwriteFundedContracts() {
        class Store implements PostedBountyStore {
            boolean offline;
            List<PostedBountyView> rows = List.of();
            public List<PostedBountyView> load() {
                if (offline) throw new IllegalStateException("read unavailable");
                return rows;
            }
            public void save(java.util.Collection<PostedBountyView> values) {
                if (offline) throw new IllegalStateException("write unavailable");
                rows = List.copyOf(values);
            }
        }
        var store = new Store();
        var escrow = new FakeEscrow();
        var service = new DefaultPostedBountyService(AudienceProvider.NONE, registry(), store, escrow);
        var creator = UUID.randomUUID();
        var now = Instant.EPOCH;
        var draft = request(BountyAudience.publicAudience(), Duration.ofHours(1));
        var first = service.create(creator, draft, now).bounty();
        store.offline = true;
        assertThrows(IllegalStateException.class, () -> service.create(creator, draft, now));
        assertThrows(IllegalStateException.class, () -> service.create(creator, draft, now));
        store.offline = false;
        var second = service.create(creator, draft, now).bounty();
        assertEquals(List.of(first, second), store.load());
        assertEquals(2, escrow.attempts);
    }

    @Test
    void retriesCheckTheExistingSubmissionBeforeMutableValidation() {
        var creator = UUID.randomUUID();
        var submission = UUID.randomUUID();
        var now = Instant.parse("2026-09-02T00:00:00Z");
        var escrow = new FakeEscrow();
        var service = new DefaultPostedBountyService(AudienceProvider.NONE, registry(),
                new InMemoryPostedBountyStore(), escrow);
        var draft = request(BountyAudience.publicAudience(), Duration.ofHours(1));
        var created = service.createValidated(creator, submission, () -> draft, now);
        var retry = service.createValidated(creator, submission, () -> {
            throw new IllegalArgumentException("Posting limit reached or player offline");
        }, now);
        assertEquals(created.bounty().bountyId(), retry.bounty().bountyId());
        assertEquals(PostedBountyService.CreateResult.Status.CREATED, retry.status());
        var invalid = service.createValidated(creator, UUID.randomUUID(), () -> {
            throw new IllegalArgumentException("Unknown target");
        }, now);
        assertEquals(PostedBountyService.CreateResult.Status.REJECTED, invalid.status());
        assertEquals(1, escrow.attempts);
    }

    @Test
    void audienceAcceptanceProgressAndPayoutAreEnforced() {
        UUID creator = UUID.randomUUID();
        UUID allowed = UUID.randomUUID();
        UUID denied = UUID.randomUUID();
        ObjectiveRegistry registry = registry();
        FakeEscrow escrow = new FakeEscrow();
        AudienceProvider audienceProvider = new AudienceProvider() {
            @Override public boolean isGroupMember(UUID playerId, String groupId) { return playerId.equals(allowed) && groupId.equals("hunters"); }
            @Override public int progressionLevel(UUID playerId, NamespacedId group) { return playerId.equals(allowed) ? 7 : 3; }
        };
        DefaultPostedBountyService service = new DefaultPostedBountyService(audienceProvider, registry,
                new InMemoryPostedBountyStore(), escrow);
        BountyAudience audience = new BountyAudience(false, Set.of(), Set.of("hunters"), Set.of(denied),
                Optional.of(NamespacedId.parse("economy_bounties:hunting")), 5, 10);
        PostedBountyService.CreateResult created = service.create(creator,
                request(audience, Duration.ofHours(1)), Instant.parse("2026-09-02T00:00:00Z"));
        assertEquals(PostedBountyService.CreateResult.Status.CREATED, created.status());
        UUID id = created.bounty().bountyId();
        assertEquals(1, escrow.funds.size());

        assertEquals(PostedBountyService.ActionResult.Status.NOT_ALLOWED,
                service.accept(creator, id, Instant.parse("2026-09-02T00:01:00Z")).status());
        assertEquals(PostedBountyService.ActionResult.Status.NOT_ALLOWED,
                service.accept(denied, id, Instant.parse("2026-09-02T00:01:00Z")).status());
        var atEvent = service.activeIds(allowed);
        assertEquals(PostedBountyService.ActionResult.Status.SUCCESS,
                service.accept(allowed, id, Instant.parse("2026-09-02T00:01:00Z")).status());
        assertTrue(service.recordProgress(new ProgressEvent(allowed, KILL, "minecraft:zombie", 3, Map.of()),
                Instant.parse("2026-09-02T00:01:01Z"), atEvent).isEmpty());
        assertTrue(service.activeIds(allowed).contains(id));

        service.recordProgress(new ProgressEvent(allowed, KILL, "minecraft:zombie", 2, Map.of()),
                Instant.parse("2026-09-02T00:02:00Z"));
        assertEquals(PostedBountyStatus.ACTIVE, service.get(id, Instant.parse("2026-09-02T00:02:00Z")).orElseThrow().status());
        service.recordProgress(new ProgressEvent(allowed, KILL, "minecraft:zombie", 1, Map.of()),
                Instant.parse("2026-09-02T00:03:00Z"));
        assertEquals(PostedBountyStatus.COMPLETED, service.get(id, Instant.parse("2026-09-02T00:03:00Z")).orElseThrow().status());
        assertEquals(PostedBountyService.ActionResult.Status.SUCCESS,
                service.claim(allowed, id, Instant.parse("2026-09-02T00:04:00Z")).status());
        assertEquals(PostedBountyStatus.CLAIMED, service.get(id, Instant.parse("2026-09-02T00:04:00Z")).orElseThrow().status());
        assertEquals(1, escrow.payouts.size());
    }

    @Test
    void openExpiryRefundsAndInFlightRefundRecoversIdempotently() {
        UUID creator = UUID.randomUUID();
        FakeEscrow escrow = new FakeEscrow();
        InMemoryPostedBountyStore store = new InMemoryPostedBountyStore();
        DefaultPostedBountyService service = new DefaultPostedBountyService(AudienceProvider.NONE, registry(), store, escrow);
        Instant start = Instant.parse("2026-09-02T00:00:00Z");
        UUID id = service.create(creator, request(BountyAudience.publicAudience(), Duration.ofMinutes(5)), start).bounty().bountyId();
        escrow.failNextRefund = true;
        PostedBountyView pending = service.get(id, start.plus(Duration.ofMinutes(6))).orElseThrow();
        assertEquals(PostedBountyStatus.EXPIRING, pending.status());
        DefaultPostedBountyService restarted = new DefaultPostedBountyService(AudienceProvider.NONE, registry(), store, escrow);
        restarted.recover(start.plus(Duration.ofMinutes(7)));
        assertEquals(PostedBountyStatus.EXPIRED, restarted.get(id, start.plus(Duration.ofMinutes(7))).orElseThrow().status());
        assertEquals(1, escrow.refunds.size());
    }

    private static PostedBountyService.CreateRequest request(BountyAudience audience, Duration lifetime) {
        return new PostedBountyService.CreateRequest("Zombie cleanup", "Kill three zombies", "minecraft:iron_sword",
                List.of(new ObjectiveDefinition(KILL, "minecraft:zombie", LongRange.fixed(3), Map.of())),
                new BigDecimal("25.00"), audience, lifetime);
    }

    private static ObjectiveRegistry registry() {
        ObjectiveRegistry registry = new ObjectiveRegistry();
        registry.register(new MatchingObjectiveType(KILL));
        return registry;
    }

    private static final class FakeEscrow implements EscrowProvider {
        final Set<UUID> funds = new HashSet<>();
        final Set<UUID> payouts = new HashSet<>();
        final Set<UUID> refunds = new HashSet<>();
        boolean failNextRefund;
        int attempts;
        boolean reject;
        boolean uncertain;
        @Override public Optional<Boolean> funded(UUID id) { return Optional.of(funds.contains(id)); }

        @Override public Result fund(UUID id, UUID creator, BigDecimal amount, Map<String, String> metadata) {
            attempts++;
            if (reject) return Result.failure("Insufficient funds");
            funds.add(id);
            if (uncertain) throw new IllegalStateException("Lost response after debit");
            return Result.success("fund-" + id);
        }
        @Override public Result payout(UUID id, UUID claimant, BigDecimal amount, Map<String, String> metadata) {
            payouts.add(id); return Result.success("pay-" + id);
        }
        @Override public Result refund(UUID id, UUID creator, BigDecimal amount, Map<String, String> metadata) {
            if (failNextRefund) { failNextRefund = false; return Result.failure("retry"); }
            refunds.add(id); return Result.success("refund-" + id);
        }
    }

    @Test
    void oldSettlementsLeaveTheHotStoreWithoutLosingReplayProtection(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        var creator = UUID.randomUUID();
        var submission = UUID.randomUUID();
        var escrow = new FakeEscrow();
        var store = new com.nstut.economybounties.data.JsonFilePostedBountyStore(dir.resolve("jobs.json"));
        var service = new DefaultPostedBountyService(AudienceProvider.NONE, registry(), store, escrow);
        var draft = request(BountyAudience.publicAudience(), Duration.ofHours(1));
        var now = Instant.parse("2026-09-02T00:00:00Z");
        var first = service.createOnce(creator, submission, draft, now).bounty();
        service.cancel(creator, first.bountyId(), now);
        for (int i = 0; i < 64; i++) {
            var job = service.create(creator, draft, now).bounty();
            service.cancel(creator, job.bountyId(), now);
        }
        assertEquals(64, store.load().size());
        var restarted = new DefaultPostedBountyService(AudienceProvider.NONE, registry(), store, escrow);
        assertEquals(PostedBountyStatus.CANCELLED, restarted.get(first.bountyId(), now).orElseThrow().status());
        assertEquals(first.bountyId(), restarted.createOnce(creator, submission, draft, now).bounty().bountyId());
        assertEquals(65, escrow.attempts);
    }

    @Test
    void progressionDoesNotGrantAnUnlistedPlayerAccess() {
        UUID allowed = UUID.randomUUID();
        var audience = new BountyAudience(false, Set.of(allowed), Set.of(), Set.of(), Optional.of(KILL), 0, 5);
        assertTrue(audience.isEligible(allowed, AudienceProvider.NONE));
        assertFalse(audience.isEligible(UUID.randomUUID(), AudienceProvider.NONE));
        var legacy = new BountyAudience(true, Set.of(), Set.of(), Set.of(), Optional.empty(), 0, 10);
        assertFalse(legacy.isEligible(allowed, AudienceProvider.NONE));
    }

    @Test
    void noSecondDebitAcrossRejectionLostResponseAndRestart(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        var escrow = new FakeEscrow();
        var store = new com.nstut.economybounties.data.JsonFilePostedBountyStore(dir.resolve("jobs.json"));
        var service = new DefaultPostedBountyService(AudienceProvider.NONE, registry(), store, escrow);
        var draft = request(BountyAudience.publicAudience(), Duration.ofHours(1));
        UUID creator = UUID.randomUUID(), rejected = UUID.randomUUID(), pending = UUID.randomUUID();
        Instant now = Instant.parse("2026-09-02T00:00:00Z");
        escrow.reject = true;
        assertEquals(PostedBountyService.CreateResult.Status.REJECTED, service.createOnce(creator, rejected, draft, now).status());
        escrow.reject = false;
        escrow.uncertain = true;
        var result = service.createOnce(creator, pending, draft, now);
        assertEquals(PostedBountyService.CreateResult.Status.FUNDING_PENDING, result.status());
        service = new DefaultPostedBountyService(AudienceProvider.NONE, registry(), store, escrow);
        service.recover(now.plusSeconds(10));
        assertEquals(PostedBountyService.CreateResult.Status.REJECTED, service.createOnce(creator, rejected, draft, now).status());
        var retry = service.createOnce(creator, pending, draft, now);
        assertEquals(result.bounty().bountyId(), retry.bounty().bountyId());
        assertEquals(PostedBountyStatus.OPEN, retry.bounty().status());
        assertEquals(2, escrow.attempts);
    }
}
