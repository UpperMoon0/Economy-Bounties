package com.nstut.economybounties.board;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Apply identical predicates before network pagination and on complete local snapshots. */
public record BoardQuery(String tab, String search, String scope, String type, String status, String sort) {
    public static final BoardQuery ORDERS = new BoardQuery("Orders", "", "All", "All", "All", "Ready");

    public BoardQuery {
        for (String field : new String[]{tab, search, scope, type, status, sort})
            if (field == null || field.length() > 128) throw new IllegalArgumentException("Invalid board filter");
    }

    public List<BoardSnapshot.OrderEntry> orders(List<BoardSnapshot.OrderEntry> entries) {
        String query = search.trim().toLowerCase(Locale.ROOT);
        Comparator<BoardSnapshot.OrderEntry> comparer = switch (sort) {
            case "Reward" -> Comparator.comparing(
                    (BoardSnapshot.OrderEntry o) -> moneyValue(o.reward())).reversed();
            case "Time" -> Comparator.comparingLong(o -> "RESTOCKING".equals(o.status()) ? o.restocksAt() : o.expiresAt());
            case "Item" -> Comparator.comparing(o -> o.item().substring(o.item().indexOf(':') + 1).toLowerCase(Locale.ROOT));
            default -> Comparator.comparingInt((BoardSnapshot.OrderEntry o) -> isReady(o) ? 0 : 1)
                    .thenComparing(Comparator.comparing(
                            (BoardSnapshot.OrderEntry o) -> moneyValue(o.reward())).reversed());
        };
        return entries.stream()
                .filter(o -> scope.equals("All")
                        || scope.equals("Personal") && "PERSONAL".equals(o.scope())
                        || scope.equals("Global") && "SHARED".equals(o.scope()))
                .filter(o -> type.equals("All") || (type.equals("Special") == o.special()))
                .filter(o -> switch (status) {
                    case "Ready" -> isReady(o);
                    case "Available" -> o.canAccept();
                    case "Taken" -> "TAKEN".equals(o.status()) || "CLAIMED".equals(o.status());
                    case "Restocking" -> "RESTOCKING".equals(o.status());
                    default -> true;
                })
                .filter(o -> query.isEmpty()
                        || (o.title() + " " + o.item().replace('_', ' ') + " " + o.item() + " " + o.rarity() + " " + o.board())
                                .toLowerCase(Locale.ROOT).contains(query))
                .sorted(comparer)
                .toList();
    }

    public List<BoardSnapshot.BountyEntry> jobs(List<BoardSnapshot.BountyEntry> items) {
        boolean postedTab = tab.equals("Posted");
        String query = search == null ? "" : search.strip().toLowerCase(Locale.ROOT);
        Comparator<BoardSnapshot.BountyEntry> comparator = switch (sort) {
            case "Reward" -> Comparator.comparing(
                    (BoardSnapshot.BountyEntry b) -> moneyValue(b.reward())).reversed();
            case "Progress" -> Comparator.comparingDouble(
                    (BoardSnapshot.BountyEntry b) -> bountyProgress(b)).reversed();
            default -> Comparator.comparingLong(b -> b.hasDeadline() ? b.expiresAtEpochSecond() : Long.MAX_VALUE);
        };
        return items.stream().filter(b -> query.isEmpty()
                || (b.title() + " " + b.subtitle() + " " + b.description()
                    + " " + b.objectives().stream().map(o -> o.target() + " " + o.target().replace('_', ' '))
                            .reduce("", (a, c) -> a + " " + c))
                        .toLowerCase(Locale.ROOT).contains(query))
                .filter(b -> switch (status) {
                    case "Active" -> b.status().equals("ACTIVE");
                    case "Claimable" -> b.canClaim();
                    case "Completed" -> b.status().equals("COMPLETED");
                    case "Expired" -> b.status().equals("EXPIRED");
                    case "Open" -> b.status().equals("OPEN") || b.status().equals("OFFERED");
                    case "Mine" -> postedTab && b.ownedByPlayer();
                    default -> true;
                })
                .sorted(comparator).toList();
    }
    private static java.math.BigDecimal moneyValue(String amount) {
        try { return new java.math.BigDecimal(amount); }
        catch (NumberFormatException error) { return java.math.BigDecimal.ZERO; }
    }
    public static boolean isReady(BoardSnapshot.OrderEntry order) {
        return order.canAccept() && order.inInventory() >= order.quantity();
    }
    public static double bountyProgress(BoardSnapshot.BountyEntry b) {
        double need = 0, made = 0;
        for (BoardSnapshot.ObjectiveEntry objective : b.objectives()) {
            need += objective.targetAmount();
            made += Math.min(objective.targetAmount(), objective.progress());
        }
        return need <= 0 ? 0 : made / (double) need;
    }
}
