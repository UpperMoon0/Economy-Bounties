package com.nstut.economybounties.board;

import java.util.List;
import java.util.Objects;

/** Version-neutral server snapshot consumed by the OpenUI bounty board. */
public record BoardSnapshot(
        List<PoolEntry> pools,
        List<BountyEntry> generated,
        List<BountyEntry> posted,
        String notice,
        List<OrderEntry> orders,
        java.util.UUID session, boolean opening, int page, int pages,
        String submission, boolean accepted, int jobs, int posts, int available, BoardQuery query, long serverTime, boolean rejected,
        String balance
) {
    /** Older snapshots have no wallet information. Do not present an unknown balance as zero. */
    public BoardSnapshot(List<PoolEntry> pools, List<BountyEntry> generated, List<BountyEntry> posted,
                         String notice, List<OrderEntry> orders, java.util.UUID session, boolean opening,
                         int page, int pages, String submission, boolean accepted, int jobs, int posts,
                         int available, BoardQuery query, long serverTime, boolean rejected) {
        this(pools, generated, posted, notice, orders, session, opening, page, pages, submission, accepted,
                jobs, posts, available, query, serverTime, rejected, null);
    }

    public BoardSnapshot(List<PoolEntry> pools, List<BountyEntry> generated,
                         List<BountyEntry> posted, String notice, List<OrderEntry> orders, String balance) {
        this(pools, generated, posted, notice, orders, null, false, 0, 1, "", false, 0, 0, 0, null, 0, false, balance);
    }

    public BoardSnapshot(List<PoolEntry> pools, List<BountyEntry> generated,
                         List<BountyEntry> posted, String notice, List<OrderEntry> orders) {
        this(pools, generated, posted, notice, orders, null);
    }

    public BoardSnapshot {
        pools = List.copyOf(pools == null ? List.of() : pools);
        generated = List.copyOf(generated == null ? List.of() : generated);
        posted = List.copyOf(posted == null ? List.of() : posted);
        notice = notice == null ? "" : notice;
        orders = List.copyOf(orders == null ? List.of() : orders);
    }

    /** Source-compatible constructor for legacy clients and unit tests. */
    public BoardSnapshot(List<PoolEntry> pools, List<BountyEntry> generated,
                         List<BountyEntry> posted, String notice) {
        this(pools, generated, posted, notice, List.of());
    }

    /** Server-generated, bounded and read-only order slot preview. */
    public record OrderEntry(
            String board, String scope, int slot, String offerId, String title,
            String item, long quantity, String reward, String rarity,
            String timer, String status, long deadlineSeconds, long expiresAt, long restocksAt,
            boolean canAccept, boolean canDiscard, long inInventory, boolean special
    ) {
        public OrderEntry(String board, String scope, int slot, String offerId, String title,
                          String item, long quantity, String reward, String rarity,
                          String timer, String status, long deadlineSeconds, long expiresAt, long restocksAt,
                          boolean canAccept, boolean canDiscard, long inInventory) {
            this(board, scope, slot, offerId, title, item, quantity, reward, rarity, timer, status,
                    deadlineSeconds, expiresAt, restocksAt, canAccept, canDiscard, inInventory, false);
        }
    }

    public record PoolEntry(String id) {
        public PoolEntry { id = requireText(id, "id"); }
    }

    public record BountyEntry(
            String id,
            String source,
            String title,
            String subtitle,
            String description,
            String reward,
            String status,
            long expiresAtEpochSecond,
            List<ObjectiveEntry> objectives,
            boolean canAccept,
            boolean canCancel,
            boolean canClaim,
            String icon,
            boolean ownedByPlayer, boolean pinned
    ) {
        public BountyEntry(String id, String source, String title, String subtitle,
                           String description, String reward, String status, long expiresAtEpochSecond,
                           List<ObjectiveEntry> objectives, boolean canAccept, boolean canCancel,
                           boolean canClaim, String icon, boolean ownedByPlayer) {
            this(id, source, title, subtitle, description, reward, status, expiresAtEpochSecond,
                    objectives, canAccept, canCancel, canClaim, icon, ownedByPlayer, false);
        }

        public boolean hasDeadline() {
            return expiresAtEpochSecond > 0 && ("OFFERED".equals(status) || "OPEN".equals(status) || "ACTIVE".equals(status));
        }

        public ObjectiveEntry nextTask() {
            return objectives.stream().filter(o -> !o.complete()).findFirst()
                    .orElse(objectives.isEmpty() ? null : objectives.get(0));
        }

        public long completedTasks() { return objectives.stream().filter(ObjectiveEntry::complete).count(); }

        /** Keep existing tests and addon constructors source-compatible. */
        public BountyEntry(String id, String source, String title, String subtitle,
                           String description, String reward, String status,
                           long expiresAtEpochSecond, List<ObjectiveEntry> objectives,
                           boolean canAccept, boolean canCancel, boolean canClaim) {
            this(id, source, title, subtitle, description, reward, status,
                    expiresAtEpochSecond, objectives, canAccept, canCancel, canClaim,
                    "minecraft:paper", false);
        }

        public BountyEntry {
            id = requireText(id, "id");
            source = requireText(source, "source");
            title = requireText(title, "title");
            subtitle = subtitle == null ? "" : subtitle;
            description = description == null ? "" : description;
            reward = reward == null ? "0" : reward;
            status = requireText(status, "status");
            icon = icon == null || icon.isBlank() ? "minecraft:paper" : icon;
            objectives = List.copyOf(objectives == null ? List.of() : objectives);
        }
    }

    public record ObjectiveEntry(
            int index,
            String type,
            String target,
            long targetAmount,
            long progress,
            boolean deliverable, Long inBag
    ) {
        public ObjectiveEntry(int index, String type, String target, long targetAmount,
                              long progress, boolean deliverable) {
            this(index, type, target, targetAmount, progress, deliverable, null);
        }

        public boolean complete() { return progress >= targetAmount; }

        public ObjectiveEntry {
            if (index < 0) throw new IllegalArgumentException("objective index must be >= 0");
            type = requireText(type, "type");
            target = requireText(target, "target");
            if (targetAmount < 0 || progress < 0) throw new IllegalArgumentException("objective amounts must be >= 0");
        }
    }

    private static String requireText(String value, String name) {
        value = Objects.requireNonNull(value, name).trim();
        if (value.isBlank()) throw new IllegalArgumentException(name + " must not be blank");
        return value;
    }
}
