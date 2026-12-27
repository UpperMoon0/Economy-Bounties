package com.nstut.economybounties.board;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BoardCodecTest {
    @Test
    void requestRoundTripPreservesCreateIntent() {
        BoardRequest original = BoardRequest.create(new BoardRequest.CreateDraft(
                "Iron delivery", "Bring the smith iron", "minecraft:iron_ingot", "125.50", 120,
                List.of(new BoardRequest.ObjectiveDraft("economy_bounties:deliver_item", "minecraft:iron_ingot", 32)),
                new BoardRequest.AudienceDraft(true, List.of(), List.of("team:smiths"), List.of(),
                        "economy_bounties:smithing", 3, 20)));

        BoardRequest decoded = BoardCodec.decodeRequest(BoardCodec.encodeRequest(original));

        assertEquals(original, decoded);
    }

    @Test
    void deliveryRoundTripPreservesExactContractAndObjective() {
        BoardRequest original = BoardRequest.deliver("posted", "00000000-0000-0000-0000-000000000001", 3,
                "economy_bounties:deliver_item", "minecraft:iron_ingot");

        BoardRequest decoded = BoardCodec.decodeRequest(BoardCodec.encodeRequest(original));

        assertEquals(original, decoded);
        assertEquals("posted", decoded.bountySource());
        assertEquals(3, decoded.objectiveIndex());
    }

    @Test
    void snapshotRoundTripPreservesActionCapabilities() {
        BoardSnapshot original = new BoardSnapshot(
                List.of(new BoardSnapshot.PoolEntry("economy_bounties:village")),
                List.of(new BoardSnapshot.BountyEntry(
                        "00000000-0000-0000-0000-000000000001", "generated", "economy_bounties:iron",
                        "Tier 2", "", "100", "ACTIVE", 1234,
                        List.of(new BoardSnapshot.ObjectiveEntry(
                                0, "economy_bounties:deliver_item", "minecraft:iron_ingot", 16, 5, true)),
                        false, true, false)),
                List.of(), "Delivered 5 items");

        BoardSnapshot decoded = BoardCodec.decodeSnapshot(BoardCodec.encodeSnapshot(original));

        assertEquals(original, decoded);
    }

    @Test
    void postedOwnershipAndItemIconSurviveSnapshotSerialization() {
        BoardSnapshot.BountyEntry mine = new BoardSnapshot.BountyEntry(
                "00000000-0000-0000-0000-000000000002", "posted", "Iron supplies",
                "Creator test", "A sample contract", "200.00", "OPEN", 9000L,
                List.of(), false, true, false, "minecraft:iron_ingot", true);
        BoardSnapshot decoded = BoardCodec.decodeSnapshot(BoardCodec.encodeSnapshot(
                new BoardSnapshot(List.of(), List.of(), List.of(mine), "", List.of())));
        assertEquals("minecraft:iron_ingot", decoded.posted().get(0).icon());
        assertTrue(decoded.posted().get(0).ownedByPlayer());
    }

    @Test
    void oneClickOrderIntentAndInventoryPreviewRoundTrip() {
        BoardRequest oneClick = BoardRequest.order(BoardRequest.Action.FULFILL_ORDER,
                "economy_bounties:farm_orders", 2,
                "11111111-2222-4333-8444-555555555555");
        assertEquals(oneClick, BoardCodec.decodeRequest(BoardCodec.encodeRequest(oneClick)));
        assertEquals(BoardRequest.Action.FULFILL_ORDER, oneClick.action());
        assertEquals(2, oneClick.objectiveIndex());
        assertThrows(IllegalArgumentException.class, () -> BoardRequest.order(BoardRequest.Action.ROLL,
                "economy_bounties:farm_orders", 0, "11111111-2222-4333-8444-555555555555"));
        var available = new BoardSnapshot.OrderEntry("economy_bounties:farm_orders", "PERSONAL", 0,
                "11111111-2222-4333-8444-555555555555", "Farmer supply", "minecraft:wheat",
                16, "55.00", "Common", "ACCEPT", "AVAILABLE", 1800,
                1800000000L, 0, true, true, 24);
        var snapshot = new BoardSnapshot(List.of(), List.of(), List.of(), "",
                List.of(available));
        var restored = BoardCodec.decodeSnapshot(BoardCodec.encodeSnapshot(snapshot));
        assertEquals(snapshot, restored);
        assertEquals(24, restored.orders().get(0).inInventory());
    }

    @Test
    void codecRejectsOversizedInboundPayloadBeforeParsing() {
        String oversized = "x".repeat(BoardCodec.MAX_JSON_CHARS + 1);
        assertThrows(IllegalArgumentException.class, () -> BoardCodec.decodeRequest(oversized));
        assertThrows(IllegalArgumentException.class, () -> BoardCodec.decodeSnapshot(oversized));
    }

    @Test
    void requestModelRejectsOversizedFieldsAndCollections() {
        assertThrows(IllegalArgumentException.class, () -> new BoardRequest.CreateDraft(
                "x".repeat(BoardRequest.MAX_TITLE_CHARS + 1), "", "minecraft:paper", "1", 60,
                List.of(), BoardRequest.AudienceDraft.publicAudience()));
        assertThrows(IllegalArgumentException.class, () -> new BoardRequest.ObjectiveDraft(
                "economy_bounties:deliver_item", "x".repeat(BoardRequest.MAX_IDENTIFIER_CHARS + 1), 1));
        assertThrows(IllegalArgumentException.class, () -> new BoardRequest.AudienceDraft(
                true,
                Collections.nCopies(BoardRequest.MAX_AUDIENCE_ENTRIES + 1, "00000000-0000-0000-0000-000000000001"),
                List.of(), List.of(), "", 0, Integer.MAX_VALUE));
    }

    @Test
    void decoderCannotBypassPerFieldBounds() {
        String oversizedPool = "x".repeat(BoardRequest.MAX_IDENTIFIER_CHARS + 1);
        String json = "{\"action\":\"ROLL\",\"poolId\":\"" + oversizedPool + "\"}";
        assertThrows(RuntimeException.class, () -> BoardCodec.decodeRequest(json));
    }

    @Test
    void codecRejectsEmptyPayloads() {
        assertThrows(IllegalArgumentException.class, () -> BoardCodec.decodeRequest(""));
        assertThrows(IllegalArgumentException.class, () -> BoardCodec.decodeSnapshot(" "));
    }

    @Test
    void rejectsExponentAndPartialBucketBeforeSubmission() {
        for (String bad : List.of("1e9999999", "0.001", "0", "-1", "1000000000.01"))
            assertThrows(IllegalArgumentException.class, () -> BoardRequest.rewardValue(bad));
        var draft = new BoardRequest.CreateDraft("Water", "", "minecraft:bucket", "1.00", 60,
                List.of(new BoardRequest.ObjectiveDraft("economy_bounties:deliver_fluid", "minecraft:water", 500)),
                new BoardRequest.AudienceDraft(true, List.of(), List.of(), List.of(), "", 0, Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> BoardRequest.create(draft));
    }

    @Test
    void pagedSnapshotsKeepEveryJobAndTheSession() {
        var entries = java.util.stream.IntStream.range(0, 200).mapToObj(i -> new BoardSnapshot.BountyEntry(
                Integer.toString(i), "posted", "Delivery:", "Creator", "\u6771".repeat(480),
                "200", "OPEN", 9000L, List.of(), false, true, false, "minecraft:iron_ingot", true)).toList();
        var board = new BoardSnapshot(List.of(), List.of(), entries, "", List.of());
        var session = java.util.UUID.randomUUID();
        var seen = new java.util.ArrayList<BoardSnapshot.BountyEntry>();
        for (int i = 0; ; i++) {
            var page = BoardCodec.page(board, i, session, i == 0, "", false);
            var decoded = BoardCodec.decodeSnapshot(BoardCodec.encodeSnapshot(page));
            assertEquals(session, decoded.session());
            assertEquals(i == 0, decoded.opening());
            seen.addAll(decoded.posted());
            if (i == decoded.pages() - 1) break;
        }
        assertEquals(entries, seen);
    }

    @Test
    void activeTabSearchAndSortRunBeforePagingAcrossBothSources() {
        var entries = java.util.stream.IntStream.range(0, 150).mapToObj(i -> new BoardSnapshot.BountyEntry(
                "p" + i, "posted", i == 149 ? "Needle" : "Delivery", "Creator", "x".repeat(400),
                Integer.toString(i), "ACTIVE", 9000L, List.of(), false, false, false,
                "minecraft:apple", i == 149)).toList();
        var job = new BoardSnapshot.BountyEntry("g", "generated", "System", "", "",
                "147.99", "ACTIVE", 9000L, List.of(), false, false, false);
        var board = new BoardSnapshot(List.of(), List.of(job), entries, "", List.of());
        var search = new BoardQuery("Posted", "needle", "All", "All", "Mine", "Expiry");
        var session = java.util.UUID.randomUUID();
        var funded = BoardCodec.page(board, 0, session, false, java.util.UUID.randomUUID().toString(), true);
        assertTrue(funded.pages() > 1);
        assertEquals("Posted", funded.query().tab());
        assertTrue(funded.accepted());
        var packet = BoardRequest.refresh().forSession(session, 0).withQuery(search);
        assertEquals(packet, BoardCodec.decodeRequest(BoardCodec.encodeRequest(packet)));
        var result = BoardCodec.page(board, 6, session, false, "", false, search);
        assertEquals(1, result.pages());
        assertEquals(List.of(entries.get(149)), result.posted());
        assertTrue(result.generated().isEmpty());
        assertTrue(result.serverTime() > 0);
        var jobs = new BoardQuery("Generated", "", "All", "All", "Active", "Reward");
        var seen = new java.util.ArrayList<BoardSnapshot.BountyEntry>();
        for (int i = 0; ; i++) {
            var page = BoardCodec.page(board, i, session, false, "", false, jobs);
            assertEquals(page, BoardCodec.decodeSnapshot(BoardCodec.encodeSnapshot(page)));
            assertTrue(page.posted().isEmpty());
            seen.addAll(page.generated());
            if (i == page.pages() - 1) break;
        }
        assertEquals(150, seen.size());
        assertEquals(entries.get(148), seen.get(0));
        assertEquals(job, seen.get(1));
        assertEquals(150, seen.stream().distinct().count());
        assertThrows(IllegalArgumentException.class,
                () -> new BoardQuery("Posted", "x".repeat(129), "", "", "", ""));
    }

    @Test
    void explicitSpecialFlagIsIndependentOfBoardName() {
        var normal = new BoardSnapshot.OrderEntry("daily", "PERSONAL", 0, "old", "Iron",
                "minecraft:iron_ingot", 1, "1", "COMMON", "NONE", "AVAILABLE", 0, 10, 0, true, true, 2);
        var special = new BoardSnapshot.OrderEntry("custom", "SHARED", 1, "new", "Iron",
                "minecraft:iron_ingot", 1, "1", "COMMON", "NONE", "AVAILABLE", 0, 10, 0, true, false, 1, true);
        var query = new BoardQuery("Orders", "iron ingot", "Global", "Special", "Ready", "Reward");
        assertEquals(List.of(special), query.orders(List.of(normal, special)));
    }
}
