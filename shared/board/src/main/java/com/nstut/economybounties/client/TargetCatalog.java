package com.nstut.economybounties.client;

import com.nstut.economybounties.board.TargetSearch;
import com.nstut.economybounties.board.TargetSearch.Entry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** Registry labels are scoped to this board screen. Server-specific lists are read on each open. */
final class TargetCatalog {
    private final Map<String, TargetSearch> indexes = new HashMap<>();

    // Keep registry-specific names and sprites in the preview even when an item
    // shares the same ID, or a mod uses a nonstandard bucket name.
    Entry lookup(String type, String id) {
        return switch (type) {
            case "economy_bounties:deliver_fluid", "economy_bounties:kill_entity",
                    "economy_bounties:mine_block" -> forType(type).byId(id);
            default -> null;
        };
    }

    TargetSearch forType(String type) {
        return switch (type) {
            case "teams", "players", "economy_bounties:visit_location" -> build(type);
            case "economy_bounties:craft_item" -> forType("economy_bounties:deliver_item");
            default -> indexes.computeIfAbsent(type, TargetCatalog::build);
        };
    }

    private static TargetSearch build(String type) {
        var entries = new ArrayList<Entry>();
        var connection = Minecraft.getInstance().getConnection();
        switch (type) {
            case "teams" -> {
                var level = Minecraft.getInstance().level;
                if (level != null) for (var team : level.getScoreboard().getPlayerTeams()) {
                    if (team.getName().contains(",")) continue; // The editor uses comma-separated entries.
                    entries.add(new Entry("team:" + team.getName(), team.getDisplayName().getString(), "minecraft:white_banner"));
                }
            }
            case "players" -> {
                if (connection != null) for (var player : connection.getOnlinePlayers()) {
                    String name = BoardScreen.playerName(player);
                    entries.add(new Entry(name, name, "minecraft:player_head"));
                }
            }
            case "economy_bounties:visit_location" -> {
                if (connection != null) for (var dimension : connection.levels()) {
                    String id = BoardScreen.dimensionId(dimension);
                    entries.add(new Entry(id, displayPath(id), ""));
                }
            }
            case "economy_bounties:deliver_fluid" -> {
                for (var fluid : BuiltInRegistries.FLUID) {
                    if (!fluid.defaultFluidState().isSource()) continue;
                    var bucket = fluid.getBucket();
                    if (bucket == null || bucket == Items.AIR) continue;
                    String id = BuiltInRegistries.FLUID.getKey(fluid).toString();
                    String sprite = BuiltInRegistries.ITEM.getKey(bucket).toString();
                    entries.add(new Entry(id, OrderItemIcons.name(sprite), sprite));
                }
            }
            case "economy_bounties:kill_entity" -> {
                for (var entity : BuiltInRegistries.ENTITY_TYPE) {
                    // Projectiles, vehicles and other non-living types cannot fire a living death event.
                    if (!net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(entity)) continue;
                    String id = BuiltInRegistries.ENTITY_TYPE.getKey(entity).toString();
                    entries.add(new Entry(id, entity.getDescription().getString(), id + "_spawn_egg"));
                }
            }
            case "economy_bounties:mine_block" -> {
                for (var block : BuiltInRegistries.BLOCK) {
                    if (block.defaultBlockState().isAir()) continue;
                    String id = BuiltInRegistries.BLOCK.getKey(block).toString();
                    entries.add(new Entry(id, block.getName().getString(),
                            BuiltInRegistries.ITEM.getKey(block.asItem()).toString()));
                }
            }
            case "economy_bounties:deliver_item" -> {
                for (var item : BuiltInRegistries.ITEM) {
                    if (item == Items.AIR) continue;
                    String id = BuiltInRegistries.ITEM.getKey(item).toString();
                    entries.add(new Entry(id, OrderItemIcons.name(id), id));
                }
            }
            default -> throw new IllegalArgumentException("Unknown target type " + type);
        }
        return new TargetSearch(entries);
    }

    private static String displayPath(String id) {
        String path = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        return Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }
}
