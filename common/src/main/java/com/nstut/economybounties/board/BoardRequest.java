package com.nstut.economybounties.board;

import java.util.ArrayList;
import java.util.List;

/** Client intent only. The server derives the acting player from the packet context. */
public record BoardRequest(
        Action action,
        String bountyId,
        String bountySource,
        String poolId,
        String objectiveType,
        String objectiveTarget,
        int objectiveIndex,
        CreateDraft create, java.util.UUID session, int page, BoardQuery query
) {
    public BoardRequest(Action action, String id, String source, String pool, String type, String target,
                        int index, CreateDraft draft) {
        this(action, id, source, pool, type, target, index, draft, null, 0, null);
    }

    public BoardRequest forSession(java.util.UUID session, int page) {
        return new BoardRequest(action, bountyId, bountySource, poolId, objectiveType,
                objectiveTarget, objectiveIndex, create, session, Math.max(0, page), query);
    }

    public BoardRequest withQuery(BoardQuery value) {
        return new BoardRequest(action, bountyId, bountySource, poolId, objectiveType,
                objectiveTarget, objectiveIndex, create, session, page, value);
    }

    public static final int MAX_IDENTIFIER_CHARS = 128;
    public static final int MAX_TITLE_CHARS = 96;
    public static final int MAX_DESCRIPTION_CHARS = 512;
    public static final int MAX_REWARD_CHARS = 13;
    public static final int MAX_OBJECTIVES = 16;
    public static final int MAX_AUDIENCE_ENTRIES = 128;
    public static final int MAX_AUDIENCE_VALUE_CHARS = 128;

    public BoardRequest {
        if (action == null) throw new NullPointerException("action");
        bountyId = bounded(bountyId, "bounty id", 64);
        bountySource = bounded(bountySource, "bounty source", 32);
        poolId = bounded(poolId, "pool id", MAX_IDENTIFIER_CHARS);
        objectiveType = bounded(objectiveType, "objective type", MAX_IDENTIFIER_CHARS);
        objectiveTarget = bounded(objectiveTarget, "objective target", MAX_IDENTIFIER_CHARS);
    }

    public enum Action {
        REFRESH,
        ACCEPT_ORDER,
        FULFILL_ORDER,
        DISCARD_ORDER,
        /** Legacy protocol value; server denies player-triggered generation. */
        @Deprecated
        ROLL,
        ACCEPT_GENERATED,
        CANCEL_GENERATED,
        CLAIM_GENERATED,
        ACCEPT_POSTED,
        CANCEL_POSTED,
        CLAIM_POSTED,
        CREATE_POSTED,
        DELIVER, PIN, UNPIN
    }

    public record CreateDraft(
            String title,
            String description,
            String icon,
            String reward,
            long lifetimeMinutes,
            List<ObjectiveDraft> objectives,
            AudienceDraft audience
    ) {
        public CreateDraft {
            title = bounded(title, "title", MAX_TITLE_CHARS);
            description = bounded(description, "description", MAX_DESCRIPTION_CHARS);
            icon = bounded(icon, "icon", MAX_IDENTIFIER_CHARS);
            reward = bounded(reward, "reward", MAX_REWARD_CHARS);
            objectives = List.copyOf(objectives == null ? List.of() : objectives);
            if (objectives.size() > MAX_OBJECTIVES) {
                throw new IllegalArgumentException("Too many bounty objectives");
            }
            audience = audience == null ? AudienceDraft.publicAudience() : audience;
        }
    }

    public record ObjectiveDraft(String type, String target, long amount) {
        public ObjectiveDraft {
            type = bounded(type, "objective type", MAX_IDENTIFIER_CHARS);
            target = bounded(target, "objective target", MAX_IDENTIFIER_CHARS);
        }
    }

    public record AudienceDraft(
            boolean publicAccess,
            List<String> allowedPlayers,
            List<String> allowedGroups,
            List<String> deniedPlayers,
            String progressionGroup,
            int minLevel,
            int maxLevel
    ) {
        public AudienceDraft {
            allowedPlayers = boundedList(allowedPlayers, "allowed player", MAX_AUDIENCE_ENTRIES, MAX_AUDIENCE_VALUE_CHARS);
            allowedGroups = boundedList(allowedGroups, "allowed group", MAX_AUDIENCE_ENTRIES, MAX_AUDIENCE_VALUE_CHARS);
            deniedPlayers = boundedList(deniedPlayers, "denied player", MAX_AUDIENCE_ENTRIES, MAX_AUDIENCE_VALUE_CHARS);
            progressionGroup = bounded(progressionGroup, "progression group", MAX_IDENTIFIER_CHARS);
        }

        public static AudienceDraft publicAudience() {
            return new AudienceDraft(true, List.of(), List.of(), List.of(), "", 0, Integer.MAX_VALUE);
        }
    }

    public static java.math.BigDecimal rewardValue(String raw) {
        if (raw == null || !raw.matches("[0-9]{1,10}([.][0-9]{1,2})?"))
            throw new IllegalArgumentException("Use a decimal reward with at most two cents digits");
        var value = new java.math.BigDecimal(raw);
        if (value.signum() <= 0 || value.compareTo(new java.math.BigDecimal("1000000000")) > 0)
            throw new IllegalArgumentException("Reward must be between 0.01 and 1000000000");
        return value;
    }

    public static void validate(CreateDraft draft) {
        if (draft == null || draft.title().isBlank()) throw new IllegalArgumentException("Enter a job title");
        rewardValue(draft.reward());
        if (draft.lifetimeMinutes() < 1 || draft.lifetimeMinutes() > 43200)
            throw new IllegalArgumentException("Lifetime must be 1..43200 minutes");
        if (draft.objectives().isEmpty()) throw new IllegalArgumentException("Add an objective");
        for (var objective : draft.objectives()) {
            com.nstut.economybounties.api.NamespacedId.parse(objective.type());
            com.nstut.economybounties.api.NamespacedId.parse(objective.target());
            if (objective.amount() < 1) throw new IllegalArgumentException("Quantity must be positive");
            if (objective.type().equals("economy_bounties:deliver_fluid") && objective.amount() % 1000 != 0)
                throw new IllegalArgumentException("Enter whole buckets in mB (1000 per bucket)");
        }
        if (!draft.icon().isBlank()) com.nstut.economybounties.api.NamespacedId.parse(draft.icon());
        var audience = draft.audience();
        if (audience.minLevel() < 0 || audience.maxLevel() < audience.minLevel())
            throw new IllegalArgumentException("Invalid level range");
        if (!audience.progressionGroup().isBlank())
            com.nstut.economybounties.api.NamespacedId.parse(audience.progressionGroup());
        else if (audience.minLevel() != 0 || audience.maxLevel() != Integer.MAX_VALUE)
            throw new IllegalArgumentException("Choose a progression group for level restrictions");
        if (!audience.publicAccess() && audience.allowedPlayers().isEmpty()
                && audience.allowedGroups().isEmpty() && audience.progressionGroup().isBlank())
            throw new IllegalArgumentException("Choose who can accept this job");
    }

    public static BoardRequest refresh() {
        return new BoardRequest(Action.REFRESH, "", "", "", "", "", -1, null);
    }

    public static BoardRequest bounty(Action action, String id) {
        return new BoardRequest(action, id, "", "", "", "", -1, null);
    }

    /** board id + slot + expected offer UUID allow the server to reject stale clicks. */
    public static BoardRequest order(Action action, String boardId, int slot, String offerId) {
        if (action != Action.ACCEPT_ORDER && action != Action.FULFILL_ORDER
                && action != Action.DISCARD_ORDER)
            throw new IllegalArgumentException("Not an order action");
        return new BoardRequest(action, offerId, "", boardId, "", "", slot, null);
    }

    public static BoardRequest deliver(String source, String bountyId, int objectiveIndex, String type, String target) {
        return new BoardRequest(Action.DELIVER, bountyId, source, "", type, target, objectiveIndex, null);
    }

    public static BoardRequest create(CreateDraft draft) {
        return create(draft, java.util.UUID.randomUUID());
    }

    public static BoardRequest create(CreateDraft draft, java.util.UUID submission) {
        validate(draft);
        return new BoardRequest(Action.CREATE_POSTED, submission.toString(), "", "", "", "", -1, draft);
    }

    private static String bounded(String value, String label, int maxChars) {
        String cleaned = value == null ? "" : value.trim();
        if (cleaned.length() > maxChars) {
            throw new IllegalArgumentException(label + " exceeds " + maxChars + " characters");
        }
        return cleaned;
    }

    private static List<String> boundedList(List<String> values, String label, int maxEntries, int maxChars) {
        if (values == null || values.isEmpty()) return List.of();
        if (values.size() > maxEntries) throw new IllegalArgumentException("Too many " + label + " entries");
        List<String> result = new ArrayList<>(values.size());
        for (String value : values) result.add(bounded(value, label, maxChars));
        return List.copyOf(result);
    }
}
