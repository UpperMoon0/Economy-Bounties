package com.nstut.economybounties.board.cli;

import com.nstut.economybounties.board.BoardRequest;
import com.nstut.economybounties.board.BoardQuery;
import com.nstut.economybounties.board.BoardSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.stream.IntStream;

/** Text interface for one connected player. Never retain a player, server or snapshot. */
public final class BountyCli {
    public static final List<String> SECTIONS = List.of("list", "orders", "jobs", "posts", "mine", "generated", "history");
    public static final List<String> ACTIONS = List.of("accept", "fulfill", "discard", "cancel", "claim", "deliver");
    public static final List<String> POST = List.of("new", "title", "description", "append", "icon", "reward",
            "lifetime", "add", "remove", "audience", "allow", "unallow", "deny", "undeny", "group", "ungroup",
            "levels", "preview", "submit", "reset");
    private static final int PAGE_SIZE = 6;
    private static final long CONFIRM_NANOS = 45_000_000_000L;
    private final LongSupplier clock;
    private BoardRequest.CreateDraft form;
    private UUID submission;
    private Pending pending;
    private boolean paymentUnconfirmed;

    public record Outcome(String notice, boolean accepted, boolean rejected) {}
    private record Pending(String code, long started, BoardRequest request) {}

    public BountyCli() { this(System::nanoTime); }

    BountyCli(LongSupplier clock) { this.clock = clock; }

    public List<String> run(String verb, String args, Supplier<BoardSnapshot> snapshot,
                            Function<BoardRequest, Outcome> perform) {
        String text = args.trim();
        require(text.length() <= 1024 && text.chars().noneMatch(c -> Character.isISOControl(c) || c == '§' || c == '\ue000'),
                "Use plain text, up to 1024 characters per command");
        if (verb.equals("help")) return help(text);
        if (verb.equals("confirm")) return confirm(text, perform);
        if (verb.equals("post")) return post(text);
        if (verb.equals("refresh")) verb = "list";
        List<CliEntry> entries = CliEntry.visible(snapshot.get());
        if (SECTIONS.contains(verb)) {
            return browse(verb, text, entries);
        }
        String[] parts = text.split("\\s+");
        require(!text.isEmpty(), "Use /bounties " + verb + " <id>" + (verb.equals("deliver") ? " <number>" : ""));
        var entry = CliEntry.find(entries, parts[0]);
        if (verb.equals("show")) {
            require(parts.length <= 2, "Use /bounties show <id> [page]");
            List<String> lines = entry.detail();
            List<String> result = new ArrayList<>();
            result.add(entry.key() + "  " + entry.summary());
            result.addAll(page("/bounties show " + parts[0], parts.length == 2 ? parts[1] : "", lines.size(), lines::get));
            var actions = ACTIONS.stream().filter(entry::allows).toList();
            if (!actions.isEmpty()) result.add("Actions · " + String.join(", ", actions) + " · /bounties <action> " + parts[0]);
            return result;
        }
        require(ACTIONS.contains(verb), "See /bounties help");
        boolean deliver = verb.equals("deliver");
        require(parts.length == (deliver ? 2 : 1), "Use /bounties " + verb + " <id>" + (deliver ? " <number>" : ""));
        BoardRequest request = entry.request(verb, deliver ? parts[1] : "");
        String warning = switch (verb) {
            case "deliver" -> {
                var objective = entry.job().objectives().stream().filter(o -> o.index() == request.objectiveIndex())
                        .findFirst().orElseThrow();
                yield "Deliver up to " + (objective.targetAmount() - objective.progress()) + " "
                        + request.objectiveTarget() + " from your inventory for " + entry.job().title() + "?";
            }
            case "fulfill" -> "Accept and consume " + entry.order().quantity() + " " + entry.order().item()
                    + " for " + money(entry.order().reward()) + "?";
            case "discard" -> "Discard the offer " + entry.order().title() + "?";
            case "cancel" -> "Cancel " + entry.job().title() + "? Delivered items cannot be returned.";
            default -> "";
        };
        if (!warning.isEmpty()) return prompt(warning, request);
        pending = null;
        return List.of(perform.apply(request).notice());
    }

    private static final List<String> ORDER_FILTERS = List.of("personal", "global", "special", "regular",
            "ready", "available", "taken", "restocking", "sort=reward", "sort=time", "sort=item", "search");
    private static final List<String> JOB_FILTERS = List.of("active", "claimable", "completed", "expired",
            "open", "sort=progress", "sort=reward", "sort=time", "search");

    private static List<String> browse(String section, String text, List<CliEntry> all) {
        var filtered = all.stream().filter(e -> e.matches(section)).toList();
        boolean orders = section.equals("orders");
        String command = "/bounties " + section;
        String page = text;
        String flags = "";
        if (orders || section.equals("jobs") || section.equals("posts")) {
            String[] args = text.split("\\s+", 2);
            boolean numbered = args[0].matches("[0-9]+");
            page = numbered ? args[0] : "";
            flags = !numbered ? text : args.length == 2 ? args[1] : "";
            String scope = "All", type = "All", status = "All", sort = orders ? "Ready" : "Time", search = "";
            String rest = flags;
            while (!rest.isEmpty()) {
                String[] parts = rest.split("\\s+", 2);
                String flag = parts[0];
                rest = parts.length == 2 ? parts[1] : "";
                require((orders ? ORDER_FILTERS : JOB_FILTERS).contains(flag), "Choose a filter with Tab or see /bounties help filters");
                String word = flag.substring(flag.indexOf('=') + 1);
                String name = word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1);
                if (flag.equals("search")) {
                    require(!rest.isBlank(), "Enter text after search");
                    search = rest;
                    break;
                } else if (flag.startsWith("sort=")) sort = name;
                else if (flag.equals("personal") || flag.equals("global")) scope = name;
                else if (flag.equals("special") || flag.equals("regular")) type = name;
                else status = name;
            }
            var query = new BoardQuery(orders ? "Orders" : section.equals("posts") ? "Posted" : "Generated",
                    search, scope, type, status, sort);
            filtered = orders
                    ? query.orders(filtered.stream().map(CliEntry::order).toList()).stream().map(CliEntry::of).toList()
                    : query.jobs(filtered.stream().map(CliEntry::job).toList()).stream().map(CliEntry::of).toList();
        }
        var rows = filtered;
        return page(command, page, rows.size(), index -> {
            var entry = rows.get(index);
            return entry.shortKey(all) + "  " + entry.summary();
        }, flags);
    }

    private List<String> post(String text) {
        String[] tokens = text.split("\\s+", 2);
        String action = tokens[0];
        String args = tokens.length == 2 ? tokens[1] : "";
        if (text.isEmpty()) return form == null ? help("post") : post("preview");
        if (action.equals("new")) {
            require(form == null, "There's already a draft. Use /bounties post preview or /bounties post reset");
            form = PostDraft.begin(args);
        } else {
            require(form != null, "Start with /bounties post new <reward> <minutes> <title>");
            switch (action) {
                case "preview" -> {
                    List<String> lines = PostDraft.preview(form);
                    List<String> result = new ArrayList<>();
                    result.add(PostDraft.summary(form));
                    result.addAll(page("/bounties post preview", args, lines.size(), lines::get));
                    return result;
                }
                case "reset" -> {
                    require(args.isEmpty(), "Use /bounties post reset");
                    return prompt((paymentUnconfirmed ? "Check your jobs and balance first. Reset cannot cancel a payment. " : "")
                            + "Discard your draft " + form.title() + "?", null);
                }
                case "submit" -> {
                    require(args.isEmpty(), "Use /bounties post submit");
                    return prompt("Fund this post? " + PostDraft.summary(form), BoardRequest.create(form, submission));
                }
                default -> {
                    require(!paymentUnconfirmed, "Retry /bounties post submit or verify your balance and /bounties mine before /bounties post reset");
                    form = PostDraft.edit(form, action, args);
                }
            }
        }
        pending = null;
        submission = UUID.randomUUID();
        return List.of(PostDraft.summary(form), "Next · /bounties post add <type> <target> <amount> · preview · submit");
    }

    private List<String> prompt(String warning, BoardRequest request) {
        pending = new Pending(UUID.randomUUID().toString().substring(0, 8), clock.getAsLong(), request);
        return List.of(warning, "Confirm within 45 s · /bounties confirm " + pending.code());
    }

    private List<String> confirm(String code, Function<BoardRequest, Outcome> perform) {
        Pending action = pending;
        require(action != null && clock.getAsLong() - action.started() < CONFIRM_NANOS,
                "No current confirmation. Repeat the original command");
        require(action.code().equals(code), "Enter the code from your latest confirmation");
        pending = null;
        if (action.request() == null) {
            form = null;
            submission = null;
            paymentUnconfirmed = false;
            return List.of("Draft discarded");
        }
        // The bound request keeps the offer UUID, objective and submission stable.
        // The authoritative server still checks current state before any mutation.
        var result = perform.apply(action.request());
        if (action.request().action() == BoardRequest.Action.CREATE_POSTED) {
            paymentUnconfirmed = !result.accepted() && !result.rejected();
            if (result.accepted()) {
                form = null;
                submission = null;
            } else if (result.rejected()) {
                submission = UUID.randomUUID();
            }
        }
        return List.of(result.notice());
    }

    private static List<String> page(String command, String text, int size, Function<Integer, String> render) {
        return page(command, text, size, render, "");
    }

    private static List<String> page(String command, String text, int size,
                                     Function<Integer, String> render, String flags) {
        int pages = size == 0 ? 1 : (size - 1) / PAGE_SIZE + 1;
        long requested = text.isBlank() ? 1 : positive(text, "Page");
        require(requested <= pages, "Choose page 1.." + pages);
        int start = ((int) requested - 1) * PAGE_SIZE;
        List<String> lines = new ArrayList<>();
        lines.add(command + " · " + requested + "/" + pages + " · " + size + (size == 1 ? " entry" : " entries"));
        for (int i = start; i < Math.min(size, start + PAGE_SIZE); i++) lines.add(render.apply(i));
        if (requested < pages) lines.add(("Next · " + command + " " + (requested + 1) + " " + flags).trim());
        return lines;
    }

    public List<String> suggest(String verb, String before, Supplier<BoardSnapshot> snapshot) {
        if (verb.equals("help")) return List.of("post", "audience", "actions", "filters");
        if (verb.equals("orders")) return ORDER_FILTERS;
        if (verb.equals("jobs") || verb.equals("posts")) return JOB_FILTERS;
        if (verb.equals("post")) {
            if (before.isEmpty()) return POST;
            if (before.equals("add")) return PostDraft.TYPES;
            if (before.equals("audience")) return List.of("public", "private");
            if (before.equals("levels")) return List.of("minecraft:experience", "clear");
            if (form != null) return switch (before) {
                case "unallow" -> form.audience().allowedPlayers();
                case "undeny" -> form.audience().deniedPlayers();
                case "ungroup" -> form.audience().allowedGroups();
                case "remove" -> IntStream.rangeClosed(1, form.objectives().size()).mapToObj(Integer::toString).toList();
                default -> List.of();
            };
        }
        if (!verb.equals("show") && !ACTIONS.contains(verb)) return List.of();
        if (!before.isEmpty() && !verb.equals("deliver")) return List.of();
        var entries = CliEntry.visible(snapshot.get());
        if (!before.isEmpty()) return CliEntry.find(entries, before).deliveryNumbers();
        return entries.stream().filter(e -> e.allows(verb)).map(CliEntry::key).toList();
    }

    static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalArgumentException(reason);
    }

    static long positive(String value, String label) {
        try {
            long n = Long.parseLong(value);
            if (n > 0) return n;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException(label + " must be a positive whole number");
    }

    static String money(String value) { return "\ue000 " + value; }

    private static List<String> help(String topic) {
        return switch (topic) {
            case "" -> List.of("Use the board for the menu · /bounties <command> · Tab suggests available IDs",
                    "Browse · list, orders, jobs, posts, mine, generated, history [page] · /bounties help filters",
                    "Inspect · show <id> [page] · o- order, g- generated job, p- player post",
                    "Act · accept, fulfill, discard, deliver, claim, cancel · /bounties help actions",
                    "Create · /bounties help post · /bounties help audience");
            case "filters" -> List.of("Use filters after the optional page number. Add search <text> last.",
                    "Orders · " + String.join(", ", ORDER_FILTERS),
                    "Jobs and posts · " + String.join(", ", JOB_FILTERS),
                    "/bounties orders ready sort=reward search wheat");
            case "actions" -> List.of("Use /bounties <action> <id> with an ID from list or Tab",
                    "accept · take an offer or job     fulfill · take and deliver a stocked order",
                    "discard · skip a personal offer     cancel · withdraw eligible work",
                    "deliver <id> <number> · turn in plain items or full buckets for one objective",
                    "claim · collect a completed reward     show <id> · check progress and allowed actions");
            case "post" -> List.of("/bounties post new <reward> <minutes> <title>",
                    "Edit with /bounties post title, description, append, icon, reward or lifetime <value>",
                    "/bounties post add <type> <namespace:target> <amount> · up to 16 objectives",
                    String.join(", ", PostDraft.TYPES) + " · fluids use 1000 mB per bucket",
                    "/bounties post remove <number> · preview [page] · submit · reset",
                    "Drafts start public. See /bounties help audience before submitting.");
            case "audience" -> List.of("/bounties post audience public|private",
                    "allow <name or UUID> · group <team:name or tag:name> · either makes the post private",
                    "deny <name or UUID> · denial takes priority · offline players require UUIDs",
                    "Undo with unallow, ungroup or undeny and the same entry",
                    "levels <namespace:group> <min> <max> · filter by XP · levels clear");
            default -> throw new IllegalArgumentException("Use /bounties help [actions|post|audience|filters]");
        };
    }
}
