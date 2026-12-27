package com.nstut.economybounties.minecraft;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.nstut.economybounties.board.cli.BountyCli;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/** Player-only, text-only commands. The placed board is the screen entry point. */
public final class BountyBoardCommands {
    private static boolean registered;
    private static final Identifier COIN = Identifier.tryParse("economy:coin");

    private BountyBoardCommands() {}

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        CommandRegistrationEvent.EVENT.register((dispatcher, registryAccess, environment) -> {
            // New dispatcher on reload. No retained references to disconnected players.
            Map<Object, BountyCli> sessions = new WeakHashMap<>();
            var root = Commands.literal("bounties").executes(c -> execute(c, sessions, "help", ""));
            for (String command : BountyCli.SECTIONS) root.then(command(sessions, command));
            for (String command : BountyCli.ACTIONS) root.then(command(sessions, command));
            for (String command : new String[]{"help", "refresh", "show", "confirm"})
                root.then(command(sessions, command));
            var post = Commands.literal("post").executes(c -> execute(c, sessions, "post", ""));
            for (String field : BountyCli.POST) post.then(branch(sessions, field, "post", field));
            dispatcher.register(root.then(post));
        });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> command(Map<Object, BountyCli> sessions, String name) {
        return branch(sessions, name, name, "");
    }

    private static LiteralArgumentBuilder<CommandSourceStack> branch(Map<Object, BountyCli> sessions,
                                                                     String name, String verb, String prefix) {
        String start = prefix.isEmpty() ? "" : prefix + " ";
        return Commands.literal(name)
                .executes(c -> execute(c, sessions, verb, prefix))
                .then(Commands.argument("arguments", StringArgumentType.greedyString())
                        .suggests((c, builder) -> suggest(c, builder, sessions, verb, start))
                        .executes(c -> execute(c, sessions, verb, start + StringArgumentType.getString(c, "arguments"))));
    }

    private static Object sessionKey(ServerPlayer player) {
        // The listener survives respawn. Offline command sources (e.g. GameTests) have no connection.
        return player.connection == null ? player : player.connection;
    }

    private static int execute(CommandContext<CommandSourceStack> context, Map<Object, BountyCli> sessions,
                               String verb, String args) throws CommandSyntaxException {
        var player = context.getSource().getPlayerOrException();
        if (!EconomyBountiesRuntime.ready()) {
            context.getSource().sendFailure(Component.literal("Economy Bounties is still starting"));
            return 0;
        }
        var session = sessions.computeIfAbsent(sessionKey(player), ignored -> new BountyCli());
        try {
            var lines = session.run(verb, args, () -> BountyBoardServer.snapshot(player, ""), request -> {
                var result = BountyBoardServer.perform(player, request);
                return new BountyCli.Outcome(result.notice(), result.accepted(), result.rejected());
            });
            for (var line : lines) player.sendSystemMessage(message(line));
            return 1;
        } catch (IllegalArgumentException error) {
            context.getSource().sendFailure(message(error.getMessage()));
            return 0;
        }
    }

    private static Component message(String line) {
        // Keep user titles literal and apply the Economy font to the coin glyph alone.
        String safe = line.replaceAll("[\\p{Cntrl}§]", " ");
        var message = Component.empty();
        int start = 0;
        for (int next; (next = safe.indexOf('\ue000', start)) >= 0;) {
            message.append(Component.literal(safe.substring(start, next)));
            message.append(Component.literal("\ue000").withStyle(s -> s.withFont(new net.minecraft.network.chat.FontDescription.Resource(COIN)).withColor(ChatFormatting.WHITE)));
            start = next + 1;
            while (start < safe.length() && safe.charAt(start) == ' ') start++;
            int end = start;
            while (end < safe.length() && (Character.isDigit(safe.charAt(end))
                    || safe.charAt(end) == '.' && end + 1 < safe.length() && Character.isDigit(safe.charAt(end + 1)))) end++;
            message.append(Component.literal(" " + safe.substring(start, end)).withStyle(ChatFormatting.GOLD));
            start = end;
        }
        return message.append(Component.literal(safe.substring(start)));
    }

    private static CompletableFuture<Suggestions> suggest(CommandContext<CommandSourceStack> context,
            SuggestionsBuilder builder, Map<Object, BountyCli> sessions, String verb, String prefix)
            throws CommandSyntaxException {
        var player = context.getSource().getPlayerOrException();
        if (!EconomyBountiesRuntime.ready()) return builder.buildFuture();
        String input = builder.getRemaining();
        int offset = input.lastIndexOf(' ') + 1;
        var word = builder.createOffset(builder.getStart() + offset);
        String before = (prefix + input.substring(0, offset)).trim().replaceAll("\\s+", " ");
        String typed = word.getRemaining().toLowerCase(Locale.ROOT);
        try {
            Stream<String> options = verb.equals("post") ? resources(before) : null;
            if (options == null) {
                var session = sessions.computeIfAbsent(sessionKey(player), ignored -> new BountyCli());
                options = session.suggest(verb, before, () -> BountyBoardServer.snapshot(player, "")).stream();
            }
            options.filter(value -> {
                String lower = value.toLowerCase(Locale.ROOT);
                return lower.startsWith(typed) || lower.substring(lower.indexOf(':') + 1).startsWith(typed);
            }).limit(60).forEach(word::suggest);
        } catch (IllegalArgumentException ignored) {
            // An incomplete ID while typing must not throw a command error.
        }
        return word.buildFuture();
    }

    private static Stream<String> resources(String before) {
        return switch (before.replace("add economy_bounties:", "add ")) {
            case "allow", "deny" -> EconomyBountiesRuntime.server().getPlayerList().getPlayers().stream()
                    .map(p -> p.getName().getString());
            case "icon", "add deliver_item", "add craft_item" -> BuiltInRegistries.ITEM.keySet().stream()
                    .map(Object::toString).filter(id -> !id.equals("minecraft:air"));
            case "add kill_entity" -> BuiltInRegistries.ENTITY_TYPE.keySet().stream().map(Object::toString)
                    .filter(id -> BountyDeliveryService.validTarget(
                            com.nstut.economybounties.api.BuiltinObjectiveTypes.KILL_ENTITY, id));
            case "add mine_block" -> BuiltInRegistries.BLOCK.keySet().stream().map(Object::toString)
                    .filter(id -> BountyDeliveryService.validTarget(
                            com.nstut.economybounties.api.BuiltinObjectiveTypes.MINE_BLOCK, id));
            case "add visit_location" -> EconomyBountiesRuntime.server().levelKeys().stream().map(key -> key.identifier().toString());
            case "add deliver_fluid" -> BuiltInRegistries.FLUID.keySet().stream().map(Object::toString)
                    .filter(id -> BountyDeliveryService.validTarget(
                            com.nstut.economybounties.api.BuiltinObjectiveTypes.DELIVER_FLUID, id));
            default -> null;
        };
    }
}
