package com.nstut.economybounties.minecraft;

import com.nstut.economybounties.api.*;
import com.nstut.economybounties.core.DeliveryReceipt;
import com.nstut.economybounties.data.JsonDirectoryBountyStateStore;
import com.nstut.economybounties.data.JsonFilePostedBountyStore;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Consumes server-side inventory before progressing one exact delivery objective. */
public final class BountyDeliveryService {
    private static final long FLUID_UNITS_PER_BUCKET = 1_000L;

    private BountyDeliveryService() { }

    public static String deliver(ServerPlayer player, String source, String bountyIdText, int objectiveIndex,
                                 String typeText, String target) {
        if (source == null || (!source.equals("generated") && !source.equals("posted"))) {
            return "Invalid bounty source";
        }
        if (objectiveIndex < 0) return "Invalid objective index";
        UUID bountyId;
        try { bountyId = UUID.fromString(bountyIdText == null ? "" : bountyIdText.trim()); }
        catch (IllegalArgumentException error) { return "Invalid bounty id"; }
        if (typeText == null || target == null || target.isBlank()) return "Missing delivery target";

        NamespacedId type = NamespacedId.parse(typeText.trim());
        target = target.trim();
        if (!BuiltinObjectiveTypes.DELIVER_ITEM.equals(type) && !BuiltinObjectiveTypes.DELIVER_FLUID.equals(type)) {
            return "This objective is not a delivery objective";
        }

        if (!EconomyBountiesRuntime.server().isSameThread()) throw new IllegalStateException("Delivery must run on server");
        if (!recoverPending(player)) return "Previous delivery awaits reconciliation";
        Instant now = Instant.now();
        var objective = selected(player, source, bountyId, objectiveIndex, type, target, now);
        if (objective == null) return "The selected bounty objective is no longer active or does not match";
        long remaining = objective.remaining();
        if (remaining == 0) return "This delivery objective is already complete";

        boolean fluid = BuiltinObjectiveTypes.DELIVER_FLUID.equals(type);
        var item = fluid ? bucket(target) : item(target);
        if (item == Items.AIR || (fluid && remaining % FLUID_UNITS_PER_BUCKET != 0))
            return "Unsupported delivery. Fluid jobs require whole 1000 mB buckets.";
        var inventory = player.getInventory();
        long wanted = fluid ? remaining / FLUID_UNITS_PER_BUCKET : remaining;
        var originals = new java.util.LinkedHashMap<Integer, ItemStack>();
        var slots = new java.util.ArrayList<DeliveryReceipt.Slot>();
        long taken = 0;
        for (int slot = 0; slot < Math.min(36, inventory.getContainerSize()) && taken < wanted; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || stack.getItem() != item || !plain(stack)) continue;
            if (fluid && stack.getCount() != 1) continue;
            originals.put(slot, stack.copy());
            int amount = (int) Math.min(wanted - taken, stack.getCount());
            slots.add(new DeliveryReceipt.Slot(slot, stack.getCount(), amount));
            taken += amount;
        }
        if (taken == 0) return "No matching plain stacks in main inventory";
        var receipt = new DeliveryReceipt(UUID.randomUUID(), player.getUUID(), source, bountyId, objectiveIndex,
                objective.progress(), fluid, target, slots);
        String marker = receipt.encode();
        long credited = receipt.amount();
        ProgressEvent event = new ProgressEvent(player.getUUID(), type, target, credited,
                ProgressScope.metadata(source, bountyId, objectiveIndex, Map.of("source", "bounty_board_delivery")));
        boolean committed = receipt.commit(() -> {
            for (var slot : slots) {
                if (fluid) inventory.setItem(slot.index(), new ItemStack(Items.BUCKET));
                else inventory.getItem(slot.index()).shrink(slot.removed());
            }
            inventory.setChanged();
            if (!player.addTag(marker)) throw new IllegalStateException("No room for inventory receipt");
            StackIdentity.checkpoint(player, marker);
        }, () -> source.equals("generated")
                ? EconomyBountiesRuntime.generated().recordProgress(event, now).stream()
                        .filter(job -> job.instanceId().equals(bountyId))
                        .mapToLong(job -> job.objectives().get(objectiveIndex).progress())
                        .findFirst().orElse(objective.progress())
                : EconomyBountiesRuntime.posted().recordProgress(event, now).stream()
                        .filter(job -> job.bountyId().equals(bountyId))
                        .mapToLong(job -> job.objectives().get(objectiveIndex).progress())
                        .findFirst().orElse(objective.progress()),
                () -> persistedProgress(receipt), () -> {
                    originals.forEach(inventory::setItem);
                    inventory.setChanged();
                    player.removeTag(marker);
                });
        // Ordinary vanilla saves clear the tag. If interrupted before that save,
        // login sees the consumed inventory plus receipt and verifies progress.
        player.removeTag(marker);
        if (!committed) return "Delivery rejected. No items were spent.";
        return "Delivered " + credited + (fluid ? " fluid units" : credited == 1 ? " item" : " items");
    }

    public static void recover(ServerPlayer player) {
        recoverPending(player);
    }

    private static boolean recoverPending(ServerPlayer player) {
        var markers = player.getTags().stream().filter(tag -> tag.startsWith(DeliveryReceipt.PREFIX)).toList();
        if (markers.isEmpty()) return true;
        try {
            if (markers.size() != 1) throw new IllegalStateException("Multiple pending deliveries");
            String marker = markers.get(0);
            var receipt = DeliveryReceipt.decode(marker, player.getUUID());
            receipt.reconcile(persistedProgress(receipt), () -> restore(player, receipt));
            player.removeTag(marker);
            return true;
        } catch (RuntimeException failure) {
            System.getLogger("economy_bounties").log(System.Logger.Level.ERROR,
                    "Pending inventory delivery for " + player.getUUID() + " requires reconciliation", failure);
            return false;
        }
    }

    private static long persistedProgress(DeliveryReceipt receipt) {
        var data = EconomyBountiesRuntime.server().getWorldPath(LevelResource.ROOT)
                .resolve("data").resolve(EconomyBountiesRuntime.MOD_ID);
        ObjectiveDefinition definition;
        long progress;
        if (receipt.source().equals("generated")) {
            var store = new JsonDirectoryBountyStateStore(data.resolve("players"));
            var objective = store.load(receipt.player()).stream().flatMap(snapshot -> snapshot.bounties().stream())
                    .filter(view -> view.instanceId().equals(receipt.bounty())).findFirst()
                    .or(() -> store.archived(receipt.player(), receipt.bounty()))
                    .orElseThrow().objectives().get(receipt.objective());
            definition = objective.definition();
            progress = objective.progress();
        } else {
            var store = new JsonFilePostedBountyStore(data.resolve("posted_bounties.json"));
            var objective = store.load().stream()
                    .filter(view -> view.bountyId().equals(receipt.bounty())).findFirst()
                    .or(() -> store.archived(receipt.bounty()))
                    .filter(view -> receipt.player().equals(view.claimantId()))
                    .orElseThrow().objectives().get(receipt.objective());
            definition = objective.definition();
            progress = objective.progress();
        }
        var type = receipt.fluid() ? BuiltinObjectiveTypes.DELIVER_FLUID : BuiltinObjectiveTypes.DELIVER_ITEM;
        if (!matches(definition, type, receipt.target())) throw new IllegalStateException("Delivery identity changed");
        return progress;
    }

    private static void restore(ServerPlayer player, DeliveryReceipt receipt) {
        var item = receipt.fluid() ? bucket(receipt.target()) : item(receipt.target());
        if (item == Items.AIR) throw new IllegalStateException("Missing delivery item");
        var inventory = player.getInventory();
        // Check every affected slot before restoring any. Never overwrite unrelated items.
        for (var slot : receipt.slots()) {
            var live = inventory.getItem(slot.index());
            int count = slot.original() - slot.removed();
            boolean matches = receipt.fluid()
                    ? live.is(Items.BUCKET) && live.getCount() == 1 && plain(live)
                    : count == 0 ? live.isEmpty() : live.is(item) && live.getCount() == count && plain(live);
            if (!matches || slot.original() > new ItemStack(item).getMaxStackSize())
                throw new IllegalStateException("Delivery inventory no longer matches");
        }
        for (var slot : receipt.slots()) inventory.setItem(slot.index(), new ItemStack(item, slot.original()));
        inventory.setChanged();
    }

    private record Selected(long progress, long remaining) {}

    private static Selected selected(ServerPlayer player, String source, UUID bountyId, int objectiveIndex,
                                       NamespacedId type, String target, Instant now) {
        if (source.equals("generated")) {
            BountyView view = EconomyBountiesRuntime.generated().get(player.getUUID(), bountyId, now).orElse(null);
            if (view == null || view.status() != BountyStatus.ACTIVE || objectiveIndex >= view.objectives().size()) return null;
            BountyObjectiveView objective = view.objectives().get(objectiveIndex);
            if (!matches(objective.definition(), type, target)) return null;
            return new Selected(objective.progress(), Math.max(0, objective.requiredAmount() - objective.progress()));
        }

        PostedBountyView view = EconomyBountiesRuntime.posted().get(bountyId, now).orElse(null);
        if (view == null || view.status() != PostedBountyStatus.ACTIVE || !player.getUUID().equals(view.claimantId())
                || objectiveIndex >= view.objectives().size()) return null;
        PostedBountyObjectiveView objective = view.objectives().get(objectiveIndex);
        if (!matches(objective.definition(), type, target)) return null;
        return new Selected(objective.progress(), Math.max(0, objective.targetAmount() - objective.progress()));
    }

    private static boolean matches(ObjectiveDefinition definition, NamespacedId type, String target) {
        return definition.type().equals(type) && definition.target().equals(target);
    }

    static boolean plain(ItemStack stack) {
        return StackIdentity.plain(stack);
    }

    private static ResourceLocation parseKey(String target) {
        var key = target == null ? null : ResourceLocation.tryParse(target);
        return key != null && key.toString().equals(target) ? key : null;
    }

    private static net.minecraft.world.item.Item item(String target) {
        var key = parseKey(target);
        return key == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(key).orElse(Items.AIR);
    }

    static net.minecraft.world.item.Item bucket(String target) {
        var key = parseKey(target);
        if (key == null) return Items.AIR;
        var fluid = BuiltInRegistries.FLUID.getOptional(key).orElse(null);
        if (fluid == null || !fluid.defaultFluidState().isSource()) return Items.AIR;
        var bucket = fluid.getBucket();
        return bucket == null ? Items.AIR : bucket;
    }

    static boolean validItem(String target) { return item(target) != Items.AIR; }

    static boolean validTarget(NamespacedId type, String target) {
        if (type.equals(BuiltinObjectiveTypes.DELIVER_ITEM) || type.equals(BuiltinObjectiveTypes.CRAFT_ITEM))
            return validItem(target);
        if (type.equals(BuiltinObjectiveTypes.DELIVER_FLUID)) return bucket(target) != Items.AIR;
        var key = parseKey(target);
        if (key == null) return false;
        if (type.equals(BuiltinObjectiveTypes.MINE_BLOCK))
            return BuiltInRegistries.BLOCK.getOptional(key).filter(block -> !block.defaultBlockState().isAir()).isPresent();
        if (type.equals(BuiltinObjectiveTypes.KILL_ENTITY))
            return BuiltInRegistries.ENTITY_TYPE.getOptional(key)
                    .filter(net.minecraft.world.entity.ai.attributes.DefaultAttributes::hasSupplier).isPresent();
        if (type.equals(BuiltinObjectiveTypes.VISIT_LOCATION))
            return EconomyBountiesRuntime.server().levelKeys().contains(ResourceKey.create(Registries.DIMENSION, key));
        return false;
    }
}
