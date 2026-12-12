package com.nstut.economybounties.data;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Read once per world. The old addon journal is a veto against replay, never proof of a balance change. */
public final class LegacyEconomyOperations {
    private static final System.Logger LOG = System.getLogger(LegacyEconomyOperations.class.getName());
    private final Set<UUID> previous = new HashSet<>();
    private final Set<UUID> reported = new HashSet<>();
    private final Predicate<UUID> confirmed;
    private final Path journal;
    private boolean unreadable;

    public LegacyEconomyOperations(Path journal, Predicate<UUID> confirmed) {
        this.confirmed = confirmed;
        this.journal = journal;
        if (Files.notExists(journal)) return;
        try (var reader = new JsonReader(Files.newBufferedReader(journal))) {
            reader.beginArray();
            while (reader.hasNext()) {
                if (reader.peek() != JsonToken.STRING) throw new IOException("Expected an operation UUID");
                String value = reader.nextString();
                UUID id = UUID.fromString(value);
                if (!id.toString().equalsIgnoreCase(value)) throw new IOException("Invalid operation UUID");
                previous.add(id);
            }
            reader.endArray();
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("Trailing journal data");
        } catch (IOException | RuntimeException failure) {
            unreadable = true;
            LOG.log(System.Logger.Level.ERROR, "Cannot read legacy payment journal " + journal +
                    ". Unconfirmed payments are blocked. Restore and reconcile it against Economy account backups before restarting.", failure);
        }
    }

    public boolean completed(UUID operation) {
        try {
            boolean paid = confirmed.test(operation);
            if (!paid && requiresConfirmation(operation))
                throw new IllegalStateException("Cannot establish legacy payment outcome");
            reported.remove(operation);
            return paid;
        } catch (RuntimeException failure) {
            report(operation, failure);
            throw failure;
        }
    }

    public boolean submit(UUID operation, BooleanSupplier durablePayment) {
        if (requiresConfirmation(operation)) completed(operation);
        try {
            // Economy also checks the endpoints, amount and payment cause for a confirmed retry.
            boolean paid = durablePayment.getAsBoolean();
            reported.remove(operation);
            return paid;
        } catch (RuntimeException failure) {
            report(operation, failure);
            throw failure;
        }
    }

    private boolean requiresConfirmation(UUID operation) {
        return unreadable || previous.contains(operation);
    }

    private void report(UUID operation, RuntimeException failure) {
        if (reported.size() < 512 && reported.add(operation)) {
            LOG.log(System.Logger.Level.ERROR, "Payment outcome uncertain for operation " + operation +
                    ". Preserve " + journal + " and Economy account files, compare receipts and balances " +
                    "against a consistent world backup, and reconcile before retrying with the same ID.", failure);
        }
    }
}
