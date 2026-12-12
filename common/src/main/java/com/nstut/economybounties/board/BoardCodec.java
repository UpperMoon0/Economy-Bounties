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
        var generated = partition(all.generated());
        var posted = partition(all.posted());
        var orders = partition(all.orders());
        int pages = Math.max(generated.size(), Math.max(posted.size(), orders.size()));
        int page = Math.max(0, Math.min(requested, pages - 1));
        String notice = all.notice();
        if (notice.length() > 256) notice = notice.substring(0, 256);
        int jobs = (int) all.generated().stream().filter(b -> b.status().equals("ACTIVE") || b.canClaim()).count()
                + (int) all.posted().stream().filter(BoardCodec::myPostedJob).count();
        return new BoardSnapshot(java.util.List.of(), generated.get(Math.min(page, generated.size()-1)),
                posted.get(Math.min(page, posted.size()-1)), notice, orders.get(Math.min(page, orders.size()-1)),
                session, opening, page, pages, submission, accepted, jobs, all.posted().size(),
                (int) all.orders().stream().filter(BoardSnapshot.OrderEntry::canAccept).count());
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
