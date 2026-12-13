package com.nstut.economybounties.board.cli;

import com.nstut.economybounties.api.BuiltinObjectiveTypes;
import com.nstut.economybounties.api.NamespacedId;
import com.nstut.economybounties.board.BoardRequest;
import com.nstut.economybounties.board.BoardRequest.AudienceDraft;
import com.nstut.economybounties.board.BoardRequest.CreateDraft;
import com.nstut.economybounties.board.BoardRequest.ObjectiveDraft;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.nstut.economybounties.board.cli.BountyCli.*;

/** A player's unfinished form. Each edit works on a copy so a rejected edit can't corrupt it. */
final class PostDraft {
    static final List<String> TYPES = BuiltinObjectiveTypes.ids().stream().map(NamespacedId::path).toList();
    private String title, description, icon, reward, progression;
    private long minutes;
    private final List<ObjectiveDraft> objectives;
    private boolean everyone;
    private final List<String> players, groups, denied;
    private int min, max;

    private PostDraft(CreateDraft form) {
        title = form.title();
        reward = form.reward();
        minutes = form.lifetimeMinutes();
        description = form.description();
        icon = form.icon();
        objectives = new ArrayList<>(form.objectives());
        var audience = form.audience();
        everyone = audience.publicAccess();
        players = new ArrayList<>(audience.allowedPlayers());
        groups = new ArrayList<>(audience.allowedGroups());
        denied = new ArrayList<>(audience.deniedPlayers());
        progression = audience.progressionGroup();
        min = audience.minLevel();
        max = audience.maxLevel();
    }

    static CreateDraft begin(String args) {
        String[] a = args.split("\\s+", 3);
        require(a.length == 3, "Use /bounties post new <reward> <minutes> <title>");
        BoardRequest.rewardValue(a[0]);
        return new CreateDraft(a[2], "", "", a[0], minutes(a[1]), List.of(), AudienceDraft.publicAudience());
    }

    static CreateDraft edit(CreateDraft form, String field, String args) {
        PostDraft edit = new PostDraft(form);
        edit.change(field, args);
        return new CreateDraft(edit.title, edit.description, edit.icon, edit.reward, edit.minutes, edit.objectives,
                new AudienceDraft(edit.everyone, edit.players, edit.groups, edit.denied,
                        edit.progression, edit.min, edit.max));
    }

    private void change(String field, String args) {
        require(!args.isBlank(), "Missing value for post " + field + ". See /bounties help post");
        switch (field) {
            case "title" -> title = args;
            case "description" -> description = args.equals("-") ? "" : args;
            case "append" -> description = description.isEmpty() ? args : description + " " + args;
            case "icon" -> icon = args.equals("-") ? "" : NamespacedId.parse(args).toString();
            case "reward" -> { BoardRequest.rewardValue(args); reward = args; }
            case "lifetime" -> minutes = minutes(args);
            case "add" -> {
                String[] parts = args.split("\\s+");
                require(parts.length == 3, "Use /bounties post add <type> <namespace:target> <amount>");
                String type = parts[0].startsWith("economy_bounties:") ? NamespacedId.parse(parts[0]).path() : parts[0];
                require(TYPES.contains(type), "Choose " + String.join(", ", TYPES));
                long amount = positive(parts[2], "Amount");
                if (type.equals("deliver_fluid")) require(amount % 1000 == 0, "Use 1000 mB per whole bucket");
                objectives.add(new ObjectiveDraft("economy_bounties:" + type,
                        NamespacedId.parse(parts[1]).toString(), amount));
            }
            case "remove" -> {
                long number = positive(args, "Objective number");
                require(number <= objectives.size(), "No such objective. Check /bounties post preview");
                objectives.remove((int) number - 1);
            }
            case "audience" -> {
                require(args.equals("public") || args.equals("private"), "Choose public or private");
                require(!args.equals("public") || (players.isEmpty() && groups.isEmpty()),
                        "Remove allowed players and groups before making this post public");
                everyone = args.equals("public");
            }
            case "allow", "deny", "group", "unallow", "undeny", "ungroup" -> {
                boolean remove = field.startsWith("un");
                boolean group = field.endsWith("group");
                var values = group ? groups : field.endsWith("deny") ? denied : players;
                if (!group) {
                    if (args.length() == 36) {
                        String canonical = UUID.fromString(args).toString();
                        require(canonical.equalsIgnoreCase(args), "Use a complete player UUID");
                        args = canonical;
                    } else require(args.matches("[A-Za-z0-9_]{1,16}"), "Enter an online player name or full UUID");
                }
                if (remove) require(values.remove(args), "That entry isn't in your draft");
                else {
                    require(!values.contains(args), "That entry is already listed");
                    values.add(args);
                    if (values != denied) everyone = false;
                }
            }
            case "levels" -> {
                if (args.equals("clear")) { progression = ""; min = 0; max = Integer.MAX_VALUE; }
                else {
                    String[] levels = args.split("\\s+");
                    require(levels.length == 3, "Use /bounties post levels <namespace:group> <min> <max> or clear");
                    progression = NamespacedId.parse(levels[0]).toString();
                    try {
                        min = Integer.parseInt(levels[1]);
                        max = Integer.parseInt(levels[2]);
                    } catch (NumberFormatException e) { throw new IllegalArgumentException("Use whole XP levels"); }
                    require(min >= 0 && min <= max, "Use 0 ≤ minimum ≤ maximum XP level");
                }
            }
            default -> throw new IllegalArgumentException("Unknown draft field. See /bounties help post");
        }
    }

    private static long minutes(String text) {
        long value = positive(text, "Lifetime in minutes");
        require(value <= 43200, "Lifetime cannot exceed 43200 minutes");
        return value;
    }

    static String summary(CreateDraft draft) {
        var a = draft.audience();
        return draft.title() + " · " + money(draft.reward()) + " · " + draft.lifetimeMinutes() + " min · "
                + draft.objectives().size() + (draft.objectives().size() == 1 ? " objective · " : " objectives · ")
                + (a.publicAccess() ? "public" : "private")
                + (a.progressionGroup().isBlank() ? "" : " · XP " + a.minLevel() + "–" + a.maxLevel())
                + " · " + a.allowedPlayers().size() + " players, " + a.allowedGroups().size() + " groups, "
                + a.deniedPlayers().size() + " denied";
    }

    static List<String> preview(CreateDraft draft) {
        List<String> lines = new ArrayList<>();
        if (!draft.description().isBlank()) lines.add(draft.description());
        if (!draft.icon().isBlank()) lines.add("Icon " + draft.icon());
        var a = draft.audience();
        if (!a.progressionGroup().isBlank()) lines.add("Progression " + a.progressionGroup());
        int number = 0;
        for (var o : draft.objectives()) lines.add("#" + (++number) + " " + o.type() + " " + o.target() + " × " + o.amount());
        a.allowedPlayers().forEach(v -> lines.add("Allow " + v));
        a.allowedGroups().forEach(v -> lines.add("Group " + v));
        a.deniedPlayers().forEach(v -> lines.add("Deny " + v));
        return lines;
    }
}
