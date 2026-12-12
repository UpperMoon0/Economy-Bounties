package com.nstut.economybounties.core;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Stored in the same vanilla player record as the inventory change until progress is durable. */
public record DeliveryReceipt(UUID nonce, UUID player, String source, UUID bounty, int objective,
                              long before, boolean fluid, String target, List<Slot> slots) {
    public static final String PREFIX = "economy_bounties.delivery.v1.";
    private static final Gson GSON = new Gson();

    public record Slot(int index, int original, int removed) {
        public Slot {
            if (index < 0 || index >= 36 || original < 1 || original > 99 || removed < 1 || removed > original)
                throw new IllegalArgumentException("Invalid delivery slot");
        }
    }

    public DeliveryReceipt {
        Objects.requireNonNull(nonce);
        Objects.requireNonNull(player);
        Objects.requireNonNull(bounty);
        slots = List.copyOf(slots);
        if (!("generated".equals(source) || "posted".equals(source)) || objective < 0 || before < 0
                || target == null || target.isBlank() || target.length() > 512
                || slots.isEmpty() || slots.size() > 36 || slots.stream().map(Slot::index).distinct().count() != slots.size()
                || fluid && slots.stream().anyMatch(slot -> slot.original != 1))
            throw new IllegalArgumentException("Invalid delivery receipt");
    }

    public long amount() {
        return slots.stream().mapToLong(Slot::removed).sum() * (fluid ? 1000 : 1);
    }

    public String encode() {
        return PREFIX + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(GSON.toJson(this).getBytes(StandardCharsets.UTF_8));
    }

    public static DeliveryReceipt decode(String tag, UUID player) {
        if (!tag.startsWith(PREFIX) || tag.length() > 8192) throw new IllegalStateException("Invalid delivery tag");
        byte[] data = Base64.getUrlDecoder().decode(tag.substring(PREFIX.length()));
        var receipt = GSON.fromJson(new String(data, StandardCharsets.UTF_8), DeliveryReceipt.class);
        if (!player.equals(receipt.player)) throw new IllegalStateException("Wrong delivery owner");
        return receipt;
    }

    /** Never return items for a committed or ambiguous progress write. */
    public boolean reconcile(long persisted, Runnable undo) {
        if (persisted == Math.addExact(before, amount())) return true;
        if (persisted != before) throw new IllegalStateException("Unexpected delivery progress");
        undo.run();
        return false;
    }

    public boolean commit(Runnable consumeAndSave, LongSupplier submit, LongSupplier readBack, Runnable undo) {
        try {
            consumeAndSave.run();
        } catch (RuntimeException failure) {
            undo.run();
            throw failure;
        }
        long progress;
        try {
            progress = submit.getAsLong();
        } catch (RuntimeException failure) {
            // An I/O error can arrive after an atomic rename. Inspect the durable store.
            try {
                progress = readBack.getAsLong();
            } catch (RuntimeException unavailable) {
                unavailable.addSuppressed(failure);
                throw unavailable;
            }
        }
        return reconcile(progress, undo);
    }
}
