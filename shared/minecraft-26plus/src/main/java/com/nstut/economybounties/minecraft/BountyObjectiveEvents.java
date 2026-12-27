package com.nstut.economybounties.minecraft;

import com.nstut.economybounties.api.BuiltinObjectiveTypes;
import com.nstut.economybounties.api.ProgressEvent;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.BlockEvent;
import dev.architectury.event.events.common.EntityEvent;
import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.event.events.common.TickEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;

/** Converts vanilla gameplay into loader-neutral bounty progress events on Minecraft 26.1.x. */
public final class BountyObjectiveEvents {
    private static boolean registered;
    private BountyObjectiveEvents() { }

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        PlayerEvent.PLAYER_JOIN.register(BountyDeliveryService::recover);
        PlayerEvent.PLAYER_QUIT.register(player -> JobTracker.remove(player.getUUID()));
        // Resolve cancellable hooks only after the underlying world mutation.
        var confirmations = new java.util.ArrayDeque<Runnable>();
        dev.architectury.event.events.common.LifecycleEvent.SERVER_STOPPED.register(server -> { confirmations.clear(); JobTracker.clear(); });
        TickEvent.SERVER_POST.register(server -> {
            int pending = confirmations.size();
            while (pending-- > 0) confirmations.remove().run();
            EconomyBountiesRuntime.maintain();
            JobTracker.tick(server);
        });
        EntityEvent.LIVING_DEATH.register((entity, source) -> {
            if (source.getEntity() instanceof ServerPlayer player) {
                String target = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
                var confirm = EconomyBountiesRuntime.deferProgress(new ProgressEvent(player.getUUID(),
                        BuiltinObjectiveTypes.KILL_ENTITY, target, 1, Map.of()));
                // Zero health alone is observable inside a cancelled death hook.
                // Give vanilla a full tick to begin death or remove the victim.
                confirmations.add(() -> confirmations.add(() -> {
                    if (entity.deathTime > 0 || entity.getRemovalReason() == net.minecraft.world.entity.Entity.RemovalReason.KILLED)
                        confirm.run();
                }));
            }
            return EventResult.pass();
        });
        BlockEvent.BREAK.register((level, pos, state, player, xp) -> {
            if (!(player instanceof ServerPlayer)) return EventResult.pass();
            String target = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            var confirm = EconomyBountiesRuntime.deferProgress(new ProgressEvent(player.getUUID(),
                    BuiltinObjectiveTypes.MINE_BLOCK, target, 1, Map.of()));
            var position = pos.immutable();
            confirmations.add(() -> {
                if (level.hasChunkAt(position) && level.getBlockState(position).getBlock() != state.getBlock())
                    confirm.run();
            });
            return EventResult.pass();
        });
        PlayerEvent.CRAFT_ITEM.register((player, stack, inventory) -> {
            if (player instanceof ServerPlayer serverPlayer && !stack.isEmpty()) {
                String target = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                EconomyBountiesRuntime.recordProgress(new ProgressEvent(serverPlayer.getUUID(), BuiltinObjectiveTypes.CRAFT_ITEM,
                        target, Math.max(1, stack.getCount()), Map.of()));
            }
        });
        PlayerEvent.CHANGE_DIMENSION.register((player, oldLevel, newLevel) ->
                EconomyBountiesRuntime.recordProgress(new ProgressEvent(player.getUUID(), BuiltinObjectiveTypes.VISIT_LOCATION,
                        newLevel.identifier().toString(), 1, Map.of("kind", "dimension"))));
    }
}
