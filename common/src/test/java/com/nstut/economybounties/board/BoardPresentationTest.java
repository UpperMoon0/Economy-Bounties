package com.nstut.economybounties.board;

import com.nstut.economybounties.board.BoardSnapshot.BountyEntry;
import com.nstut.economybounties.board.BoardSnapshot.ObjectiveEntry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BoardPresentationTest {
    @Test
    void timeSortUsesRefillAndCompletedJobsHaveNoDeadline() {
        var next = new BoardSnapshot.OrderEntry("board", "PERSONAL", 0, "a", "Iron",
                "minecraft:iron_ingot", 1, "1", "COMMON", "NONE", "RESTOCKING", 0, 500, 5, false, false, 0);
        var later = new BoardSnapshot.OrderEntry("board", "PERSONAL", 1, "b", "Gold",
                "minecraft:gold_ingot", 1, "1", "COMMON", "NONE", "RESTOCKING", 0, 100, 300, false, false, 0);
        var query = new BoardQuery("Orders", "", "All", "All", "Restocking", "Time");
        assertEquals(List.of(next, later), query.orders(List.of(later, next)));
        assertFalse(new BountyEntry("id", "posted", "Test", "", "", "5", "COMPLETED",
                100, List.of(), false, false, true).hasDeadline());
    }

    @Test
    void jobsMatchSpacedNamesAndRawIdentifiers() {
        var task = new ObjectiveEntry(0, "deliver_item", "minecraft:oak_log", 3, 0, true);
        var job = new BountyEntry("id", "posted", "Supplies", "", "", "5", "ACTIVE",
                100, List.of(task), false, false, false);
        for (String term : List.of("Oak Log", "minecraft:oak_log")) {
            var query = new BoardQuery("Generated", term, "All", "All", "All", "Expiry");
            assertEquals(List.of(job), query.jobs(List.of(job)));
        }
    }

    @Test
    void inventoryIsSeparateFromCreditedProgress() {
        var done = new ObjectiveEntry(0, "mine_block", "stone", 3, 3, false);
        var next = new ObjectiveEntry(1, "deliver_item", "apple", 10, 2, true, 12L);
        var job = new BountyEntry("id", "posted", "Orchard", "", "", "50", "ACTIVE",
                100, List.of(done, next), false, false, false, "minecraft:apple", false, true);
        var snapshot = new BoardSnapshot(null, null, List.of(job), "");
        var decoded = BoardCodec.decodeSnapshot(BoardCodec.encodeSnapshot(snapshot)).posted().get(0);
        assertTrue(decoded.pinned());
        assertEquals(1, decoded.completedTasks());
        assertEquals(next, decoded.nextTask());
        assertFalse(decoded.nextTask().complete());
        assertNull(decoded.objectives().get(0).inBag());
    }

    @Test
    void olderSnapshotWithNoTasksHasNoPin() {
        var snapshot = BoardCodec.decodeSnapshot("""
                {"generated":[{"id":"a","source":"generated","title":"Job",
                "reward":"1","status":"OFFERED","objectives":[]}]}
                """);
        var job = snapshot.generated().get(0);
        assertFalse(job.pinned());
        assertNull(job.nextTask());
    }

    @Test
    void walletSurvivesPagingAndWireRoundTripWithoutRounding() {
        var all = new BoardSnapshot(null, null, null, "", List.of(), "12345.67001");
        var page = BoardCodec.page(all, 0, UUID.randomUUID(), true, "", false, BoardQuery.ORDERS);
        assertEquals(all.balance(), BoardCodec.decodeSnapshot(BoardCodec.encodeSnapshot(page)).balance());
        assertNull(BoardCodec.decodeSnapshot("{}").balance());
    }

    @Test
    void trackingKeepsSourceAndSession() {
        for (var action : List.of(BoardRequest.Action.PIN, BoardRequest.Action.UNPIN)) {
            var request = new BoardRequest(action, UUID.randomUUID().toString(), "posted",
                    "", "", "", -1, null).forSession(UUID.randomUUID(), 2);
            assertEquals(request, BoardCodec.decodeRequest(BoardCodec.encodeRequest(request)));
        }
    }
}
