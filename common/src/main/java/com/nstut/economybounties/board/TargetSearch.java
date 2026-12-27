package com.nstut.economybounties.board;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Immutable, name-sorted index for one picker. Only visible rows create widgets. */
public final class TargetSearch {
    public record Entry(String id, String name, String sprite) {}
    private record Indexed(Entry entry, String name, String id, String path) {}
    private final java.util.Map<String, Entry> byId = new java.util.HashMap<>();
    private final List<Indexed> index;
    private final List<Entry> all;

    public TargetSearch(List<Entry> entries) {
        all = entries.stream().filter(e -> e.id().length() <= BoardRequest.MAX_IDENTIFIER_CHARS)
                .sorted(java.util.Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Entry::id)).toList();
        index = all.stream().map(e -> {
            byId.put(e.id(), e);
            String id = e.id().toLowerCase(Locale.ROOT);
            return new Indexed(e, e.name().toLowerCase(Locale.ROOT), id, id.substring(id.indexOf(':') + 1));
        }).toList();
    }

    public Entry byId(String id) { return byId.get(id); }

    public List<Entry> find(String query) {
        String q = query.strip().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return all;
        String[] words = q.split("\\s+");
        var exact = new ArrayList<Entry>();
        var prefix = new ArrayList<Entry>();
        var other = new ArrayList<Entry>();
        next: for (var row : index) {
            for (var word : words)
                if (!row.name.contains(word) && !row.id.contains(word)) continue next;
            if (row.id.equals(q) || row.path.equals(q) || row.name.equals(q)) exact.add(row.entry);
            else if (row.name.startsWith(q) || row.path.startsWith(q)) prefix.add(row.entry);
            else other.add(row.entry);
        }
        exact.addAll(prefix);
        exact.addAll(other);
        return List.copyOf(exact);
    }
}
