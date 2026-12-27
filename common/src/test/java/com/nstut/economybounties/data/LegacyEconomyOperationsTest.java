package com.nstut.economybounties.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LegacyEconomyOperationsTest {
    @TempDir Path directory;
    private final UUID operation = UUID.randomUUID();

    @Test void unconfirmedLegacyIdCannotBeReplayedOrRejectedAsUnfunded() throws IOException {
        Path journal = directory.resolve("economy_operations.json");
        Files.writeString(journal, "[\"" + operation + "\"]");
        var guard = new LegacyEconomyOperations(journal, id -> false);
        Files.writeString(journal, "[]"); // world-scoped snapshot, no per-request reload
        assertThrows(IllegalStateException.class, () -> guard.completed(operation));
        assertThrows(IllegalStateException.class, () -> guard.submit(operation, () -> fail("Duplicate transfer")));
        assertTrue(guard.submit(UUID.randomUUID(), () -> true));
        assertEquals("[]", Files.readString(journal), "The legacy journal is read-only");
    }

    @Test void corruptJournalRequiresPositiveDurableConfirmation() throws IOException {
        Path journal = directory.resolve("economy_operations.json");
        for (String data : new String[]{"[", "[\"invalid\"]", "null", "[] true"}) {
            Files.writeString(journal, data);
            var guard = new LegacyEconomyOperations(journal, operation::equals);
            assertThrows(IllegalStateException.class, () -> guard.submit(UUID.randomUUID(), () -> fail("Replay")));
            assertTrue(guard.completed(operation));
            assertTrue(guard.submit(operation, () -> true));
        }
    }

    @Test void missingJournalDoesNotRestrictNewPaymentsOrSwallowErrors() {
        var guard = new LegacyEconomyOperations(directory.resolve("absent.json"), id -> false);
        assertFalse(guard.completed(operation));
        assertFalse(guard.submit(operation, () -> false));
        assertThrows(IllegalStateException.class, () ->
                guard.submit(operation, () -> { throw new IllegalStateException("Uncertain checkpoint"); }));
    }
}
