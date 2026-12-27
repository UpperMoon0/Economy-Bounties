package com.nstut.economybounties.board;

import com.nstut.economybounties.board.TargetSearch.Entry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class TargetSearchTest {
    @Test
    void listsAllMatchesAndCanFindLastPage() {
        var entries = IntStream.range(0, 1200)
                .mapToObj(i -> new Entry("mod:item_" + i, "Material " + i, "")).toList();
        var index = new TargetSearch(entries);
        assertEquals(1200, index.find("  ").size());
        assertEquals(1200, index.find("material").size());
        assertEquals(List.of(entries.get(1199)), index.find("mod:item_1199"));
        assertTrue(index.find("missing").isEmpty());
    }

    @Test
    void searchesLocalizedNamesAndIdsWithoutMergingEqualNames() {
        var first = new Entry("mod:blue_ore", "Blaues Erz", "");
        var second = new Entry("other:blue_ore", "Blaues Erz", "");
        var shard = new Entry("mod:blue_ore_shard", "A shard", "");
        var index = new TargetSearch(List.of(shard, second, first));
        assertEquals(List.of(first, second, shard), index.find("BLUE_ORE"));
        assertEquals(List.of(first), index.find(" Erz   MOD: "));
        assertEquals(List.of(first, second), index.find("blaues"));
        assertEquals(first, index.find("mod:blue_ore").get(0));
    }

    @Test
    void hidesEntriesThatCannotBeSent() {
        var exact = new Entry("m:" + "a".repeat(BoardRequest.MAX_IDENTIFIER_CHARS - 2), "Valid", "");
        var tooLong = new Entry(exact.id() + "b", "Invalid", "");
        assertEquals(List.of(exact), new TargetSearch(List.of(exact, tooLong)).find(""));
    }
}
