package com.nstut.economybounties.board;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/** Small JSON wire codec shared by all Minecraft networking generations. */
public final class BoardCodec {
    public static final int MAX_JSON_CHARS = 48_000;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private BoardCodec() { }

    public static String encodeRequest(BoardRequest value) {
        String json = checked(GSON.toJson(value));
        // Leave room for the channel and framing on the legacy serverbound payload.
        if (json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 32000)
            throw new IllegalArgumentException("Job request is too large. Shorten the audience list.");
        return json;
    }
    public static String encodeSnapshot(BoardSnapshot value) { return checked(GSON.toJson(value)); }

    public static BoardRequest decodeRequest(String json) {
        BoardRequest value = GSON.fromJson(requireBounded(json), BoardRequest.class);
        if (value == null) throw new IllegalArgumentException("Empty board request");
        return value;
    }

    public static BoardSnapshot decodeSnapshot(String json) {
        BoardSnapshot value = GSON.fromJson(requireBounded(json), BoardSnapshot.class);
        if (value == null) throw new IllegalArgumentException("Empty board snapshot");
        return value;
    }

    /** Page each collection independently. Leave room for the envelope and notices. */
    public static BoardSnapshot page(BoardSnapshot all, int requested, java.util.UUID session,
                                     boolean opening, String submission, boolean accepted) {
        return page(all, requested, session, opening, submission, accepted, null);
    }

    public static BoardSnapshot page(BoardSnapshot all, int requested, java.util.UUID session,
                                     boolean opening, String submission, boolean accepted, BoardQuery query) {
        return page(all, requested, session, opening, submission, accepted, query, false);
    }

    public static BoardSnapshot page(BoardSnapshot all, int requested, java.util.UUID session,
                                     boolean opening, String submission, boolean accepted, BoardQuery query,
                                     boolean rejected) {
        // Small boards are instant to search locally. On larger boards, page only the
        // active tab after merging personal work, filtering and sorting the entire dataset.
        var generated = partition(all.generated());
        var posted = partition(all.posted());
        var orders = partition(all.orders());
        if (generated.size() + posted.size() + orders.size() == 3) query = null;
        else if (query == null && submission != null && !submission.isBlank()) {
            // Funding omits browser filters from its bounded request. A partial reply
            // still needs a query so the client keeps server-side search and paging.
            query = new BoardQuery("Posted", "", "All", "All", "All", "Expiry");
        }
        if (query != null) {
            generated = partition(query.tab().equals("Generated") ? query.jobs(java.util.stream.Stream.concat(
                    all.generated().stream(), all.posted().stream().filter(BoardCodec::myPostedJob)).toList()) : java.util.List.of());
            posted = partition(query.tab().equals("Posted") ? query.jobs(all.posted()) : java.util.List.of());
            orders = partition(query.tab().equals("Orders") ? query.orders(all.orders()) : java.util.List.of());
        }
        int pages = Math.max(generated.size(), Math.max(posted.size(), orders.size()));
        int page = Math.max(0, Math.min(requested, pages - 1));
        String notice = all.notice();
        if (notice.length() > 256) notice = notice.substring(0, 256);
        int jobs = (int) all.generated().stream().filter(b -> b.status().equals("ACTIVE") || b.canClaim()).count()
                + (int) all.posted().stream().filter(BoardCodec::myPostedJob).count();
        return new BoardSnapshot(java.util.List.of(), page < generated.size() ? generated.get(page) : java.util.List.of(),
                page < posted.size() ? posted.get(page) : java.util.List.of(), notice, page < orders.size() ? orders.get(page) : java.util.List.of(),
                session, opening, page, pages, submission, accepted, jobs, all.posted().size(),
                (int) all.orders().stream().filter(BoardSnapshot.OrderEntry::canAccept).count(), query,
                java.time.Instant.now().getEpochSecond(), rejected, all.balance());
    }

    public static boolean myPostedJob(BoardSnapshot.BountyEntry b) {
        return !b.ownedByPlayer() && (b.status().equals("ACTIVE") || b.canClaim());
    }

    private static <T> java.util.List<java.util.List<T>> partition(java.util.List<T> entries) {
        var pages = new java.util.ArrayList<java.util.List<T>>();
        java.util.List<T> page = new java.util.ArrayList<>();
        int size = 0;
        for (T entry : entries) {
            int cost = GSON.toJson(entry).length() + 1;
            if (cost > 15000) throw new IllegalArgumentException("Oversized job definition");
            if (size + cost > 15000) {
                pages.add(page);
                page = new java.util.ArrayList<>();
                size = 0;
            }
            page.add(entry);
            size += cost;
        }
        pages.add(page);
        return pages;
    }

    private static String checked(String json) {
        if (json.length() > MAX_JSON_CHARS) throw new IllegalArgumentException("Bounty board payload exceeds " + MAX_JSON_CHARS + " characters");
        return json;
    }

    private static String requireBounded(String json) {
        if (json == null || json.isBlank()) throw new IllegalArgumentException("Empty bounty board payload");
        if (json.length() > MAX_JSON_CHARS) throw new IllegalArgumentException("Bounty board payload is too large");
        return json;
    }
}
