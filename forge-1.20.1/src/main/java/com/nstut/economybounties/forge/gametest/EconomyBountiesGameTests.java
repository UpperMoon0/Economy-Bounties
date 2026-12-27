package com.nstut.economybounties.forge.gametest;

import com.nstut.economybounties.api.BountyDefinition;
import com.nstut.economybounties.api.BountyService;
import com.nstut.economybounties.api.BountyStatus;
import com.nstut.economybounties.api.BountyView;
import com.nstut.economybounties.api.BuiltinObjectiveTypes;
import com.nstut.economybounties.api.DecimalRange;
import com.nstut.economybounties.api.LongRange;
import com.nstut.economybounties.api.NamespacedId;
import com.nstut.economybounties.api.ObjectiveDefinition;
import com.nstut.economybounties.api.RewardDefinition;
import com.nstut.economybounties.core.DeliveryReceipt;
import com.nstut.economybounties.minecraft.BountyDeliveryService;
import net.minecraft.world.level.storage.PlayerDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import com.nstut.economybounties.minecraft.EconomyBountiesRuntime;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Real-server coverage for runtime binding and finite-resource delivery semantics. */
@GameTestHolder(EconomyBountiesRuntime.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EconomyBountiesGameTests {
    private EconomyBountiesGameTests() { }

    @GameTest(template = "economy_bounties_gametest_empty", timeoutTicks = 80)
    public static void defeatTargets(GameTestHelper helper) {
        if (com.nstut.economybounties.minecraft.DefeatTargets.supported(net.minecraft.world.entity.EntityType.ENDER_DRAGON)
                || com.nstut.economybounties.minecraft.DefeatTargets.supported(net.minecraft.world.entity.EntityType.ARMOR_STAND)
                || !com.nstut.economybounties.minecraft.DefeatTargets.supported(net.minecraft.world.entity.EntityType.ZOMBIE))
            throw new AssertionError("Defeat targets must support standard death confirmation");
        helper.succeed();
    }

    @GameTest(template = "economy_bounties_gametest_empty", timeoutTicks = 80)
    public static void bountyCommandsStayInChatWithoutAPlayConnection(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var feedback = new java.util.ArrayList<String>();
        // A board snapshot would require a real play connection. Only the text
        // path can complete with this deliberately disconnected player.
        var player = new ServerPlayer(server, helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "BountyCliTester")) {
            @Override public void sendSystemMessage(net.minecraft.network.chat.Component message) {
                feedback.add(message.getString());
            }
        };
        helper.assertTrue(player.connection == null, "CLI fixture unexpectedly has a play connection");
        var dispatcher = server.getCommands().getDispatcher();
        var source = player.createCommandSourceStack();
        Map<String, String> commands = new java.util.LinkedHashMap<>();
        commands.put("bounties", "/bounties help actions");
        commands.put("bounties help", "/bounties help post");
        commands.put("bounties refresh", "/bounties list");
        commands.put("bounties post new 12.35 60 Apple cart", "Apple cart");
        commands.put("bounties post add deliver_item minecraft:apple 3", "1 objective");
        commands.put("bounties post add craft_item minecraft:bread 1", "2 objectives");
        commands.put("bounties post group team:farmers", "private");
        commands.put("bounties post preview", "#2 economy_bounties:craft_item minecraft:bread");
        for (var step : commands.entrySet()) {
            feedback.clear();
            try {
                helper.assertTrue(dispatcher.execute(step.getKey(), source) == 1, "Command failed: " + step.getKey());
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                throw new AssertionError("Could not dispatch " + step.getKey(), e);
            }
            helper.assertTrue(feedback.stream().anyMatch(line -> line.contains(step.getValue())),
                    "Missing text feedback for " + step.getKey());
        }
        helper.assertTrue(feedback.stream().anyMatch(line -> line.contains("\ue000 12.35")),
                "The preview must preserve the coin glyph and cents");
        helper.assertTrue(EconomyBountiesRuntime.posted().listCreatedBy(player.getUUID(), Instant.now()).isEmpty(),
                "Previewing a draft must not submit it");
        helper.succeed();
    }

    @GameTest(template = "economy_bounties_gametest_empty", timeoutTicks = 80)
    public static void generatedDeliveriesConsumeRealInventoryAndCompleteExactObjectives(GameTestHelper helper) {
        helper.assertTrue(EconomyBountiesRuntime.ready(),
                "Economy Bounties runtime must be ready before GameTests execute");

        // A mock network login lacks a Netty channel for Forge's join hooks.
        var server = helper.getLevel().getServer();
        var storage = playerStorage(server);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "BountyTester")) {
            @Override public boolean addTag(String tag) {
                boolean added = super.addTag(tag);
                // Forge omits disconnected players from saveAll. Exercise the same
                // vanilla playerdata serializer and world files for the offline fixture.
                if (added && tag.startsWith(DeliveryReceipt.PREFIX)) storage.save(this);
                return added;
            }
        };
        NamespacedId group = NamespacedId.parse("economy_bounties:gametest_delivery");
        BountyDefinition definition = new BountyDefinition(
                NamespacedId.parse("economy_bounties:gametest_delivery"),
                group,
                1,
                0,
                100,
                1,
                List.of(
                        new ObjectiveDefinition(
                                BuiltinObjectiveTypes.DELIVER_ITEM,
                                "minecraft:iron_ingot",
                                new LongRange(5, 5),
                                Map.of()),
                        new ObjectiveDefinition(
                                BuiltinObjectiveTypes.DELIVER_FLUID,
                                "minecraft:water",
                                new LongRange(1_000, 1_000),
                                Map.of())),
                new RewardDefinition(new DecimalRange(BigDecimal.ONE, BigDecimal.ONE), Map.of()),
                Duration.ofMinutes(5),
                Duration.ZERO,
                Set.of("gametest"));

        EconomyBountiesRuntime.replaceData(List.of(definition), Map.of());
        Instant now = Instant.now();
        BountyView offered = EconomyBountiesRuntime.generated().rollOffer(
                        player.getUUID(),
                        group,
                        new BountyService.RollContext(helper.getLevel().getSeed(), 0, 0, now))
                .orElseThrow(() -> new AssertionError("GameTest bounty must roll"));
        BountyView active = EconomyBountiesRuntime.generated()
                .accept(player.getUUID(), offered.instanceId(), now.plusMillis(1))
                .orElseThrow(() -> new AssertionError("GameTest bounty must accept"));
        helper.assertTrue(active.status() == BountyStatus.ACTIVE,
                "Accepted GameTest bounty must become active");

        ItemStack named = new ItemStack(Items.IRON_INGOT, 5);
        named.setHoverName(net.minecraft.network.chat.Component.literal("Keepsake"));
        player.getInventory().setItem(0, named);
        player.getInventory().setItem(40, new ItemStack(Items.IRON_INGOT, 5));
        BountyDeliveryService.deliver(player, "generated", offered.instanceId().toString(), 0,
                BuiltinObjectiveTypes.DELIVER_ITEM.toString(), "minecraft:iron_ingot");
        helper.assertTrue(named.getCount() == 5 && player.getOffhandItem().getCount() == 5,
                "Delivery must leave renamed and equipped items alone");
        helper.assertTrue(EconomyBountiesRuntime.generated().get(player.getUUID(), offered.instanceId(),
                Instant.now()).orElseThrow().objectives().get(0).progress() == 0,
                "Excluded stacks cannot advance an objective");
        player.getInventory().setItem(40, ItemStack.EMPTY);

        // Recreate a crash immediately after the consumed inventory reached disk
        // and before objective progress was written.
        player.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        var interrupted = new DeliveryReceipt(java.util.UUID.randomUUID(), player.getUUID(), "generated",
                offered.instanceId(), 0, 0, false, "minecraft:iron_ingot",
                List.of(new DeliveryReceipt.Slot(0, 8, 5)));
        helper.assertTrue(player.addTag(interrupted.encode()), "Could not save interrupted inventory");
        reloadInventory(player);
        BountyDeliveryService.recover(player);
        helper.assertTrue(countItem(player, Items.IRON_INGOT) == 8, "Uncredited delivery must restore five items");
        BountyDeliveryService.recover(player);
        helper.assertTrue(countItem(player, Items.IRON_INGOT) == 8, "Recovery must not double-refund");
        String itemResult = BountyDeliveryService.deliver(
                player,
                "generated",
                offered.instanceId().toString(),
                0,
                BuiltinObjectiveTypes.DELIVER_ITEM.toString(),
                "minecraft:iron_ingot");

        BountyView afterItems = EconomyBountiesRuntime.generated()
                .get(player.getUUID(), offered.instanceId(), Instant.now())
                .orElseThrow(() -> new AssertionError("Delivered bounty must still exist"));
        helper.assertTrue(afterItems.objectives().get(0).progress() == 5,
                "Item delivery must credit exactly the required five items");
        helper.assertTrue(afterItems.objectives().get(1).progress() == 0,
                "Item delivery must not fan out to the fluid objective");
        helper.assertTrue(afterItems.status() == BountyStatus.ACTIVE,
                "Completing only the item objective must leave the bounty active");
        helper.assertTrue(countItem(player, Items.IRON_INGOT) == 3,
                "Server inventory must retain exactly the three undelivered iron ingots");
        helper.assertTrue(itemResult.startsWith("Delivered 5 item"),
                "Item delivery response must report the credited amount");

        // Replay the same inventory file after progress made it to disk.
        reloadInventory(player);
        BountyDeliveryService.recover(player);
        helper.assertTrue(countItem(player, Items.IRON_INGOT) == 3, "Credited checkpoint must not refund");
        player.getInventory().add(new ItemStack(Items.WATER_BUCKET));
        String fluidResult = BountyDeliveryService.deliver(
                player,
                "generated",
                offered.instanceId().toString(),
                1,
                BuiltinObjectiveTypes.DELIVER_FLUID.toString(),
                "minecraft:water");

        reloadInventory(player);
        BountyDeliveryService.recover(player);
        BountyView afterFluid = EconomyBountiesRuntime.generated()
                .get(player.getUUID(), offered.instanceId(), Instant.now())
                .orElseThrow(() -> new AssertionError("Completed bounty must still exist"));
        helper.assertTrue(afterFluid.objectives().get(0).progress() == 5,
                "Fluid delivery must not change the completed item objective");
        helper.assertTrue(afterFluid.objectives().get(1).progress() == 1_000,
                "Fluid delivery must credit exactly one bucket worth of fluid");
        helper.assertTrue(afterFluid.status() == BountyStatus.COMPLETED,
                "Completing both exact objectives must complete the bounty");
        helper.assertTrue(countItem(player, Items.WATER_BUCKET) == 0,
                "Delivered water bucket must be consumed");
        helper.assertTrue(countItem(player, Items.BUCKET) == 1,
                "Fluid delivery must return one empty bucket to the server inventory");
        helper.assertTrue(fluidResult.startsWith("Delivered 1000 fluid units"),
                "Fluid delivery response must report the credited amount");

        helper.succeed();
    }

    private static int countItem(ServerPlayer player, Item item) {
        int total = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    private static void reloadInventory(ServerPlayer player) {
        var file = player.getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR)
                .resolve(player.getStringUUID() + ".dat");
        try {
            var saved = net.minecraft.nbt.NbtIo.readCompressed(file.toFile());
            player.getInventory().load(saved.getList("Inventory", net.minecraft.nbt.Tag.TAG_COMPOUND));
            var tags = saved.getList("Tags", net.minecraft.nbt.Tag.TAG_STRING);
            for (int i = 0; i < tags.size(); i++) {
                String marker = tags.getString(i);
                if (marker.startsWith(DeliveryReceipt.PREFIX)) {
                    player.getTags().add(marker);
                    return;
                }
            }
            throw new AssertionError("Missing delivery receipt in playerdata");
        } catch (java.io.IOException error) {
            throw new AssertionError("Missing durable playerdata", error);
        }
    }

    private static PlayerDataStorage playerStorage(net.minecraft.server.MinecraftServer server) {
        for (var field : net.minecraft.server.MinecraftServer.class.getDeclaredFields()) {
            if (field.getType() != PlayerDataStorage.class) continue;
            try {
                field.setAccessible(true);
                return (PlayerDataStorage) field.get(server);
            } catch (IllegalAccessException error) {
                throw new AssertionError(error);
            }
        }
        throw new AssertionError("Missing GameTest player storage");
    }
}
