package com.nstut.economybounties.data;

import com.nstut.economybounties.api.PostedBountyStore;
import com.nstut.economybounties.api.PostedBountyView;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

/** Atomic JSON file store suitable for a per-world server data directory. */
public final class JsonFilePostedBountyStore implements PostedBountyStore {
    private final Path path;
    private final PostedBountyJsonCodec codec;

    public JsonFilePostedBountyStore(Path path) { this(path, new PostedBountyJsonCodec()); }
    public JsonFilePostedBountyStore(Path path, PostedBountyJsonCodec codec) {
        this.path = path.toAbsolutePath().normalize();
        this.codec = codec;
    }

    @Override
    public synchronized Collection<PostedBountyView> load() {
        if (Files.notExists(path)) return List.of();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return codec.decode(reader);
        } catch (IOException | RuntimeException error) {
            throw new IllegalStateException("Failed to load posted bounties from " + path, error);
        }
    }

    private JsonFilePostedBountyStore history(java.util.UUID id) {
        return new JsonFilePostedBountyStore(path.resolveSibling(path.getFileName() + ".settled")
                .resolve(id + ".json"), codec);
    }

    @Override public boolean archive(PostedBountyView view) {
        history(view.bountyId()).save(List.of(view));
        return true;
    }

    @Override public java.util.Optional<PostedBountyView> archived(java.util.UUID id) {
        return history(id).load().stream().filter(v -> v.bountyId().equals(id)).findFirst();
    }

    @Override
    public synchronized void save(Collection<PostedBountyView> bounties) {
        try {
            BountyCheckpoint.write(path, codec.encode(bounties));
        } catch (IOException error) {
            throw new IllegalStateException("Failed to save posted bounties to " + path, error);
        }
    }
}
