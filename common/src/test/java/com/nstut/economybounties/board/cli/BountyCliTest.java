package com.nstut.economybounties.board.cli;

import com.nstut.economybounties.board.BoardRequest;
import com.nstut.economybounties.board.BoardSnapshot;
import com.nstut.economybounties.board.BoardSnapshot.BountyEntry;
import com.nstut.economybounties.board.BoardSnapshot.ObjectiveEntry;
import com.nstut.economybounties.board.BoardSnapshot.OrderEntry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static com.nstut.economybounties.board.BoardRequest.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class BountyCliTest {
    private static final String JOB = "11111111-1111-4111-8111-111111111111";
    private static final String OFFER = "22222222-2222-4222-8222-222222222222";
    private static final String POST = "33333333-3333-4333-8333-333333333333";
    private static final String ITEM = "minecraft:apple";
    private static final String TYPE = "economy_bounties:deliver_item";
    private long time;
    private final BountyCli cli = new BountyCli(() -> time);
    private final List<BoardRequest> requests = new ArrayList<>();
    private boolean funded, rejected;
    private BoardSnapshot board = new BoardSnapshot(List.of(), List.of(job(JOB, "generated")),
            List.of(job(POST, "posted")), "", List.of(order(OFFER, 4)));

    private static OrderEntry order(String id, int slot) {
        return new OrderEntry("test:garden", "PERSONAL", slot, id, "Apples", ITEM, 4, "1.25", "COMMON",
                "FIXED", "AVAILABLE", 120, 0, 0, true, true, 6, true);
    }

    private static BountyEntry job(String id, String source) {
        return new BountyEntry(id, source, "Parcel", "test", "Fruit delivery", "1.25", "ACTIVE", 0,
                List.of(new ObjectiveEntry(0, "economy_bounties:craft_item", ITEM, 2, 1, false),
                        new ObjectiveEntry(1, TYPE, ITEM, 10, 3, true)), true, true, true);
    }

    private String run(String command) {
        String[] fields = command.split(" ", 2);
        return String.join("\n", cli.run(fields[0], fields.length == 1 ? "" : fields[1], () -> board, request -> {
            requests.add(request);
            return new BountyCli.Outcome("server notice", funded, rejected);
        }));
    }

    private String prompt(String command) {
        String lines = run(command);
        assertTrue(lines.contains("/bounties confirm "), lines);
        return lines.substring(lines.lastIndexOf("/bounties ") + "/bounties ".length());
    }

    @Test void readsArePagedAndUseVisibleEntriesBeforeFiltering() {
        var orders = IntStream.range(0, 8).mapToObj(i -> order(UUID.randomUUID().toString(), i)).toList();
        board = new BoardSnapshot(List.of(), board.generated(), board.posted(), "", orders);
        assertTrue(run("list").contains("Next · /bounties list 2"));
        assertTrue(run("orders personal special ready search apple").contains("/bounties orders 2 personal special ready search apple"));
        assertTrue(run("orders 2 personal special ready search apple").contains("2/2"));
        assertTrue(run("orders global").contains("0 entries"));
        assertTrue(run("orders regular").contains("0 entries"));
        assertTrue(run("jobs active search apple").contains("2 entries"));
        assertTrue(run("posts sort=reward").contains("1 entry"));
        assertTrue(run("show p-33333333").contains("#2 " + TYPE));
        assertTrue(run("list 2").contains("\ue000 1.25"));
        assertThrows(IllegalArgumentException.class, () -> run("orders 4"));
        assertThrows(IllegalArgumentException.class, () -> run("orders badfilter"));
        assertTrue(requests.isEmpty());
    }

    @Test void resolvesBySourceAndRejectsMissingOrAmbiguousIds() {
        assertEquals("server notice", run("accept o-22222222"));
        run("accept g-11111111");
        run("claim g-11111111");
        run("accept p-33333333");
        run("claim " + POST);
        run(prompt("cancel g-11111111"));
        run(prompt("cancel p-33333333"));
        assertEquals(List.of(ACCEPT_ORDER, ACCEPT_GENERATED, CLAIM_GENERATED, ACCEPT_POSTED, CLAIM_POSTED,
                CANCEL_GENERATED, CANCEL_POSTED), requests.stream().map(BoardRequest::action).toList());
        board = new BoardSnapshot(List.of(), board.generated(), List.of(job(JOB, "posted")), "");
        assertThrows(IllegalArgumentException.class, () -> run("claim 11111111"));
        assertThrows(IllegalArgumentException.class, () -> run("claim " + POST));
        assertThrows(IllegalArgumentException.class, () -> run("roll test:pool"));
        assertEquals(7, requests.size());
    }

    @Test void confirmationKeepsTheOriginalOfferAndIsSingleUseBoundToOnePlayer() {
        String confirm = prompt("fulfill o-22222222");
        assertThrows(IllegalArgumentException.class, () -> new BountyCli().run("confirm",
                confirm.split(" ")[1], () -> board, request -> fail("different player")));
        assertTrue(requests.isEmpty());
        board = new BoardSnapshot(List.of(), List.of(), List.of(), "", List.of(order(JOB, 4)));
        assertEquals("server notice", run(confirm));
        assertEquals(BoardRequest.order(FULFILL_ORDER, "test:garden", 4, OFFER), requests.get(0));
        assertThrows(IllegalArgumentException.class, () -> run(confirm));
        String expired = prompt("discard o-11111111");
        time += 45_000_000_000L;
        assertThrows(IllegalArgumentException.class, () -> run(expired));
        assertEquals(1, requests.size());
        run(prompt("discard o-11111111"));
        assertEquals(DISCARD_ORDER, requests.get(1).action());
    }

    @Test void deliveryUsesCurrentObjectiveIndexAndServerTerms() {
        assertEquals(List.of("2"), cli.suggest("deliver", "g-11111111", () -> board));
        assertThrows(IllegalArgumentException.class, () -> run("deliver g-11111111 1"));
        String confirm = prompt("deliver p-33333333 2");
        assertTrue(requests.isEmpty());
        run(confirm);
        assertEquals(BoardRequest.deliver("posted", POST, 1, TYPE, ITEM), requests.get(0));
    }

    @Test void createsMultiObjectiveAudienceAndPreservesSubmissionOnRetry() {
        run("post new 19.45 120 Fruit hamper");
        run("post description Bring apples.");
        run("post append Include water.");
        run("post icon minecraft:apple");
        run("post add deliver_item minecraft:apple 7");
        run("post add deliver_fluid minecraft:water 2000");
        run("post allow Alex");
        run("post group team:gardeners");
        run("post deny " + JOB);
        run("post levels minecraft:experience 5 60");
        String stale = prompt("post submit");
        run("post reward 20.01");
        assertThrows(IllegalArgumentException.class, () -> run(stale));
        String confirmed = prompt("post submit");
        assertTrue(requests.isEmpty());
        run(confirmed);
        var first = requests.get(0);
        assertEquals(CREATE_POSTED, first.action());
        assertEquals("20.01", first.create().reward());
        assertEquals("Bring apples. Include water.", first.create().description());
        assertEquals(2, first.create().objectives().size());
        assertEquals(new BoardRequest.AudienceDraft(false, List.of("Alex"), List.of("team:gardeners"),
                List.of(JOB), "minecraft:experience", 5, 60), first.create().audience());
        assertThrows(IllegalArgumentException.class, () -> run("post reward 0.50"));
        funded = true;
        run(prompt("post submit"));
        assertEquals(first, requests.get(1));
        assertThrows(IllegalArgumentException.class, () -> run("post submit"));
    }

    @Test void confirmedRejectionAllowsEditingAndFreshSubmission() {
        run("post new 3.25 60 Bread");
        run("post add craft_item minecraft:bread 3");
        rejected = true;
        run(prompt("post submit"));
        rejected = false;
        funded = true;
        run(prompt("post submit"));
        assertNotEquals(requests.get(0).bountyId(), requests.get(1).bountyId());
    }

    @Test void invalidEditsAreAtomicAndNoPaymentIsMadeForInvalidDrafts() {
        assertThrows(IllegalArgumentException.class, () -> run("post new 0 10 Invalid"));
        run("post new 1.01 20 Test");
        assertThrows(IllegalArgumentException.class, () -> run("post add deliver_fluid minecraft:water 500"));
        assertThrows(IllegalArgumentException.class, () -> run("post submit"));
        run("post add craft_item minecraft:bread 3");
        run("post add mine_block minecraft:coal_ore 2");
        run("post remove 1");
        run("post audience private");
        assertThrows(IllegalArgumentException.class, () -> run("post submit"));
        run("post allow Alex");
        run("post unallow Alex");
        run("post levels minecraft:experience 2 10");
        assertThrows(IllegalArgumentException.class, () -> run("post levels minecraft:experience 10 5"));
        assertTrue(run("post preview").contains("XP 2–10"));
        assertTrue(run("post preview").contains("#1 economy_bounties:mine_block"));
        run(prompt("post reset"));
        assertThrows(IllegalArgumentException.class, () -> run("post preview"));
        assertTrue(requests.isEmpty());
    }
}
