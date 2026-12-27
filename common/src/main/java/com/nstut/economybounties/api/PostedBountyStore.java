package com.nstut.economybounties.api;

import java.util.Collection;

/** Durable server-global store for player-created bounties. */
public interface PostedBountyStore {
    Collection<PostedBountyView> load();
    default boolean archive(PostedBountyView terminal) { return false; }
    default java.util.Optional<PostedBountyView> archived(java.util.UUID id) { return java.util.Optional.empty(); }

    void save(Collection<PostedBountyView> bounties);
}
