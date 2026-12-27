package com.nstut.economybounties.board.cli;

import com.nstut.economybounties.board.BoardCodec;
import com.nstut.economybounties.board.BoardQuery;
import com.nstut.economybounties.board.BoardRequest;
import com.nstut.economybounties.board.BoardSnapshot;
import com.nstut.economybounties.board.BoardSnapshot.BountyEntry;
import com.nstut.economybounties.board.BoardSnapshot.OrderEntry;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.nstut.economybounties.board.BoardRequest.Action.*;
import static com.nstut.economybounties.board.cli.BountyCli.*;

/** Keep source and offer identity together. A page number or slot is never an action ID. */
record CliEntry(String key, OrderEntry order, BountyEntry job) {
    static CliEntry of(OrderEntry order) {
        return new CliEntry(order.offerId().isBlank() ? "" : "o-" + order.offerId(), order, null);
    }

    static CliEntry of(BountyEntry job) {
        return new CliEntry((job.source().equals("generated") ? "g-" : "p-") + job.id(), null, job);
    }

    static List<CliEntry> visible(BoardSnapshot board) {
        List<CliEntry> all = new ArrayList<>();
        board.orders().forEach(order -> all.add(of(order)));
        board.generated().forEach(job -> all.add(of(job)));
        board.posted().forEach(job -> all.add(of(job)));
        return all;
    }

    static CliEntry find(List<CliEntry> entries, String input) {
        String prefix = input.toLowerCase(Locale.ROOT);
        boolean marked = prefix.matches("[ogp]-.*");
        require((marked ? prefix.substring(2) : prefix).matches("[0-9a-f]{8}[0-9a-f-]{0,28}"),
                "Use an ID from /bounties list or press Tab");
        CliEntry found = null;
        for (var entry : entries) {
            if (entry.key.isEmpty() || !entry.key.startsWith(prefix, marked ? 0 : 2)) continue;
            require(found == null, "Ambiguous ID. Use the full ID including o-, g- or p-");
            found = entry;
        }
        require(found != null, "No matching entry. Check /bounties list for current IDs");
        return found;
    }

    String shortKey(List<CliEntry> all) {
        if (key.isEmpty()) return "—";
        String prefix = key.substring(0, Math.min(10, key.length()));
        return all.stream().anyMatch(other -> !other.key.equals(key) && other.key.startsWith(prefix)) ? key : prefix;
    }

    boolean matches(String section) {
        if (section.equals("list")) return true;
        if (order != null) return section.equals("orders");
        return switch (section) {
            case "jobs" -> job.source().equals("generated") || BoardCodec.myPostedJob(job);
            case "posts" -> job.source().equals("posted");
            case "mine" -> job.ownedByPlayer();
            case "generated" -> job.source().equals("generated");
            case "history" -> Set.of("CLAIMED", "CANCELLED", "EXPIRED").contains(job.status());
            default -> false;
        };
    }

    boolean allows(String verb) {
        return switch (verb) {
            case "show" -> !key.isEmpty();
            case "accept" -> order != null ? order.canAccept() : job.canAccept();
            case "fulfill" -> order != null && order.canAccept();
            case "discard" -> order != null && order.canDiscard();
            case "claim" -> job != null && job.canClaim();
            case "cancel" -> job != null && job.canCancel();
            case "deliver" -> job != null && job.objectives().stream().anyMatch(o -> o.deliverable());
            default -> false;
        };
    }

    List<String> deliveryNumbers() {
        return job == null ? List.of() : job.objectives().stream().filter(o -> o.deliverable())
                .map(o -> Integer.toString(o.index() + 1)).toList();
    }

    String summary() {
        if (order != null) {
            if (key.isEmpty()) return order.board() + " slot " + (order.slot() + 1) + " · " + order.status()
                    + remaining("restocks", order.restocksAt());
            return order.title() + " · " + (order.special() ? "SPECIAL " : "")
                    + (BoardQuery.isReady(order) ? "READY" : order.status()) + " · " + money(order.reward()) + " · "
                    + order.item() + " " + order.inInventory() + "/" + order.quantity();
        }
        return job.title() + " · " + job.status() + " · " + money(job.reward())
                + (job.ownedByPlayer() ? " · your post" : "");
    }

    List<String> detail() {
        List<String> lines = new ArrayList<>();
        if (order != null) {
            lines.add(order.board() + " · " + order.scope() + " slot " + (order.slot() + 1) + " · " + order.rarity());
            lines.add(order.timer() + " · " + order.deadlineSeconds() + " s"
                    + ("RESTOCKING".equals(order.status()) ? remaining("restocks", order.restocksAt()) : remaining("expires", order.expiresAt())));
        } else {
            lines.add(job.source() + " · " + job.subtitle() + (job.hasDeadline() ? remaining("expires", job.expiresAtEpochSecond()) : ""));
            if (!job.description().isBlank()) lines.add(job.description());
            for (var o : job.objectives()) {
                lines.add("#" + (o.index() + 1) + " " + o.type() + " " + o.target() + " "
                        + o.progress() + "/" + o.targetAmount() + (o.deliverable() ? " · deliver" : ""));
            }
        }
        return lines;
    }

    private static String remaining(String label, long epoch) {
        if (epoch <= 0 || epoch == Long.MAX_VALUE) return "";
        long seconds = Math.max(0, epoch - Instant.now().getEpochSecond());
        return " · " + label + " in " + (seconds >= 60 ? seconds / 60 + " min" : seconds + " s");
    }

    BoardRequest request(String verb, String number) {
        require(allows(verb), "You can't " + verb + " this entry. Check /bounties show " + key);
        if (order != null) {
            var action = switch (verb) {
                case "accept" -> ACCEPT_ORDER;
                case "fulfill" -> FULFILL_ORDER;
                case "discard" -> DISCARD_ORDER;
                default -> throw new IllegalArgumentException("Unknown order action");
            };
            return BoardRequest.order(action, order.board(), order.slot(), order.offerId());
        }
        if (verb.equals("deliver")) {
            for (var o : job.objectives()) {
                if (o.deliverable() && number.equals(Integer.toString(o.index() + 1)))
                    return BoardRequest.deliver(job.source(), job.id(), o.index(), o.type(), o.target());
            }
            throw new IllegalArgumentException("Choose a delivery objective number from " + String.join(", ", deliveryNumbers()));
        }
        boolean generated = job.source().equals("generated");
        return BoardRequest.bounty(switch (verb) {
            case "accept" -> generated ? ACCEPT_GENERATED : ACCEPT_POSTED;
            case "cancel" -> generated ? CANCEL_GENERATED : CANCEL_POSTED;
            case "claim" -> generated ? CLAIM_GENERATED : CLAIM_POSTED;
            default -> throw new IllegalArgumentException("Unknown job action");
        }, job.id());
    }
}
