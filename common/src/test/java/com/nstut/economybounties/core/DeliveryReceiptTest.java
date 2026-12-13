package com.nstut.economybounties.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class DeliveryReceiptTest {
    private final UUID player = UUID.randomUUID();
    private final DeliveryReceipt receipt = new DeliveryReceipt(UUID.randomUUID(), player, "generated",
            UUID.randomUUID(), 0, 5, false, "minecraft:iron_ingot",
            List.of(new DeliveryReceipt.Slot(3, 8, 2), new DeliveryReceipt.Slot(9, 3, 3)));

    @Test void restartAtEachCommitBoundary(@TempDir Path directory) throws IOException {
        Path inventory = directory.resolve("player");
        Path objective = directory.resolve("objective");
        for (int boundary = 0; boundary <= 3; boundary++) {
            Files.writeString(inventory, "11");
            Files.writeString(objective, "5");
            if (boundary >= 1) Files.writeString(inventory, "6 " + receipt.encode());
            if (boundary >= 2) Files.writeString(objective, "10");
            if (boundary >= 3) Files.writeString(inventory, "6");
            var fields = Files.readString(inventory).split(" ");
            var items = new AtomicInteger(Integer.parseInt(fields[0]));
            long progress = Long.parseLong(Files.readString(objective));
            if (fields.length == 2) {
                var pending = DeliveryReceipt.decode(fields[1], player);
                assertEquals(receipt, pending);
                boolean committed = pending.reconcile(progress, () -> pending.slots().forEach(
                        slot -> items.addAndGet(slot.removed())));
                assertEquals(boundary >= 2, committed);
            }
            assertEquals(16, items.get() + progress, "Lost or duplicated items at boundary " + boundary);
            assertEquals(boundary >= 2 ? 6 : 11, items.get());
        }
    }

    @Test void checkpointFailureRestoresWithoutSubmitting() {
        var items = new AtomicInteger(11);
        assertThrows(IllegalStateException.class, () -> receipt.commit(() -> {
            items.addAndGet(-5);
            throw new IllegalStateException("playerdata failure");
        }, () -> fail("Premature progress"), () -> fail("Premature readback"), () -> items.set(11)));
        assertEquals(11, items.get());
    }

    @Test void progressFailureBeforeAndAfterRename() {
        for (long persisted : new long[]{5, 10}) {
            var inventory = new AtomicInteger(11);
            boolean result = receipt.commit(() -> inventory.addAndGet(-5),
                    () -> { throw new IllegalStateException("save failure"); },
                    () -> persisted, () -> inventory.set(11));
            assertEquals(persisted == 10, result);
            assertEquals(16, persisted + inventory.get());
        }
    }

    @Test void rejectedProgressRestoresOnlyUnspentItems() {
        var refunds = new AtomicInteger();
        assertFalse(receipt.commit(() -> {}, () -> 5, () -> fail(), refunds::incrementAndGet));
        assertEquals(1, refunds.get());
        assertThrows(IllegalStateException.class, () -> receipt.reconcile(7, refunds::incrementAndGet));
        assertThrows(IllegalStateException.class, () -> receipt.commit(() -> {}, () -> {
            throw new IllegalStateException("uncertain");
        }, () -> { throw new IllegalStateException("store unavailable"); }, refunds::incrementAndGet));
        assertEquals(1, refunds.get(), "Ambiguous receipts must remain pending");
    }

    @Test void validatesFluidUnitsOwnerAndSlotIdentity() {
        var bucket = new DeliveryReceipt.Slot(0, 1, 1);
        var water = new DeliveryReceipt(UUID.randomUUID(), player, "posted", UUID.randomUUID(),
                1, 1000, true, "minecraft:water", List.of(bucket));
        assertEquals(1000, water.amount());
        assertTrue(water.reconcile(2000, () -> fail("Double refund")));
        assertThrows(IllegalStateException.class, () -> DeliveryReceipt.decode(water.encode(), UUID.randomUUID()));
        assertThrows(IllegalArgumentException.class, () -> new DeliveryReceipt(UUID.randomUUID(), player,
                "posted", UUID.randomUUID(), 1, 1000, true, "minecraft:water", List.of(bucket, bucket)));
        assertThrows(IllegalArgumentException.class, () -> new DeliveryReceipt.Slot(36, 5, 2));
        assertThrows(IllegalArgumentException.class, () -> new DeliveryReceipt.Slot(5, 1, 2));
    }
}
