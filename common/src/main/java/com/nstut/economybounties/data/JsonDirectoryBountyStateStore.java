package com.nstut.economybounties.data;

import com.nstut.economybounties.api.BountyStateStore;
import com.nstut.economybounties.api.BountyView;
import java.util.List;
import com.nstut.economybounties.api.PlayerBountyStateSnapshot;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

/** Atomic per-player JSON persistence for generated bounty state. */
public final class JsonDirectoryBountyStateStore implements BountyStateStore {
    private final Path directory;
    private final PlayerBountyStateJsonCodec codec;

    public JsonDirectoryBountyStateStore(Path directory) { this(directory, new PlayerBountyStateJsonCodec()); }
    public JsonDirectoryBountyStateStore(Path directory, PlayerBountyStateJsonCodec codec) {
        this.directory = directory.toAbsolutePath().normalize();
        this.codec = codec;
    }

    @Override
    public synchronized Optional<PlayerBountyStateSnapshot> load(UUID playerId) {
        Path path = path(playerId);
        if (Files.notExists(path)) return Optional.empty();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            PlayerBountyStateSnapshot snapshot = codec.decode(reader);
            if (!playerId.equals(snapshot.playerId())) throw new IllegalStateException("Player state file contains the wrong UUID");
            return Optional.of(snapshot);
        } catch (IOException | RuntimeException error) {
            throw new IllegalStateException("Failed to load bounty state " + path, error);
        }
    }

    @Override
    public synchronized void save(PlayerBountyStateSnapshot snapshot) {
        Path path = path(snapshot.playerId());
        try {
            BountyCheckpoint.write(path, codec.encode(snapshot));
        } catch (IOException error) {
            throw new IllegalStateException("Failed to save bounty state " + path, error);
        }
    }

    private JsonDirectoryBountyStateStore history(UUID instance) {
        return new JsonDirectoryBountyStateStore(directory.resolve("settled").resolve(instance.toString()), codec);
    }

    @Override public boolean archive(BountyView view) {
        history(view.instanceId()).save(new PlayerBountyStateSnapshot(view.playerId(), List.of(view), List.of(), List.of()));
        return true;
    }

    @Override public Optional<BountyView> archived(UUID player, UUID instance) {
        return history(instance).load(player).flatMap(s -> s.bounties().stream()
                .filter(v -> v.instanceId().equals(instance)).findFirst());
    }

    private Path path(UUID playerId) { return directory.resolve(playerId + ".json"); }
}
