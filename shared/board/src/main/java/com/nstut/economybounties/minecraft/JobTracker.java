package com.nstut.economybounties.minecraft;

import com.nstut.economybounties.board.BoardRequest;
import com.nstut.economybounties.board.BoardSnapshot.BountyEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One session-only pin per player. Only send the action bar when verified progress changes. */
final class JobTracker {
    private record Job(String source, UUID id) {
        BountyEntry read(UUID player, Instant now) {
            if ("posted".equals(source)) {
                return EconomyBountiesRuntime.posted().get(id, now)
                        .filter(v -> player.equals(v.claimantId()))
                        .map(v -> BountyBoardServer.postedEntry(player, v, null)).orElse(null);
            }
            if (!"generated".equals(source)) return null;
            return EconomyBountiesRuntime.generated().get(player, id, now)
                    .filter(v -> player.equals(v.playerId()))
                    .map(v -> BountyBoardServer.generatedEntry(v, null)).orElse(null);
        }
    }

    private record Pin(Job job, String last) {}
    private static final Map<UUID, Pin> pins = new HashMap<>();

    static void remove(UUID player) { pins.remove(player); }
    static void clear() { pins.clear(); }

    static boolean pinned(UUID player, String source, UUID id) {
        var pin = pins.get(player);
        return pin != null && pin.job().equals(new Job(source, id));
    }

    static String change(ServerPlayer player, BoardRequest request) {
        UUID owner = player.getUUID();
        var job = new Job(request.bountySource(), UUID.fromString(request.bountyId()));
        if (request.action() == BoardRequest.Action.UNPIN) {
            pins.computeIfPresent(owner, (key, pin) -> pin.job().equals(job) ? null : pin);
            return "Tracking stopped";
        }
        var entry = job.read(owner, Instant.now());
        if (entry == null || !"ACTIVE".equals(entry.status())) return "Only your active jobs can be pinned";
        pins.put(owner, new Pin(job, ""));
        return "Pinned · progress appears above the hotbar";
    }

    static void tick(MinecraftServer server) {
        if (pins.isEmpty() || server.getTickCount() % 20 != 0 || !EconomyBountiesRuntime.ready()) return;
        var it = pins.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            var player = server.getPlayerList().getPlayer(e.getKey());
            if (player == null) { it.remove(); continue; }
            var pin = e.getValue();
            BountyEntry job;
            try {
                job = pin.job().read(e.getKey(), Instant.now());
            } catch (RuntimeException failure) {
                it.remove();
                System.getLogger(JobTracker.class.getName()).log(System.Logger.Level.WARNING,
                        "Unable to refresh pinned job", failure);
                player.sendSystemMessage(Component.literal("Tracking stopped · reopen the board to retry"), true);
                continue;
            }
            if (job == null || !"ACTIVE".equals(job.status())) {
                it.remove();
                player.sendSystemMessage(Component.literal(job != null && job.canClaim()
                        ? "✓ Job complete · Claim at the board" : "Job tracking ended"), true);
                continue;
            }
            String message = progress(job);
            if (!message.equals(pin.last())) {
                player.sendSystemMessage(Component.literal(message), true);
                e.setValue(new Pin(pin.job(), message));
            }
        }
    }

    static String progress(BountyEntry job) {
        var task = job.nextTask();
        if (task == null) return "Pinned · " + job.title();
        String target = task.target().substring(task.target().indexOf(':') + 1).replace('_', ' ');
        String verb = switch (task.type().substring(task.type().indexOf(':') + 1)) {
            case "deliver_item", "deliver_fluid" -> "Deliver";
            case "kill_entity" -> "Defeat";
            case "craft_item" -> "Craft";
            case "mine_block" -> "Mine";
            case "visit_location" -> "Visit";
            default -> "Progress";
        };
        if (target.length() > 28) target = target.substring(0, 27) + "…";
        return "◆ " + verb + " · " + target + "  " + task.progress() + "/" + task.targetAmount()
                + (task.type().endsWith(":deliver_fluid") ? " mB" : "")
                + (job.objectives().size() > 1 ? "  ·  " + job.completedTasks() + "/" + job.objectives().size() + " tasks" : "");
    }
}
