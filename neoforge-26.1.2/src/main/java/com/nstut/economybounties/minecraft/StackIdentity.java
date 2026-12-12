package com.nstut.economybounties.minecraft;

import com.nstut.economybounties.data.BountyCheckpoint;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;

final class StackIdentity {
    private StackIdentity() { }

    /** Vanilla logs save failures. Verify the unique nonce from the authoritative file before crediting. */
    static void checkpoint(ServerPlayer player, String marker) {
        var server = EconomyBountiesRuntime.server();
        var file = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getStringUUID() + ".dat");
        server.getPlayerList().saveAll();
        try {
            var saved = NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            if (!saved.getListOrEmpty("Tags").contains(StringTag.valueOf(marker)))
                throw new IllegalStateException("Delivery inventory was not persisted");
            BountyCheckpoint.force(file);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot confirm inventory checkpoint", failure);
        }
    }

    static boolean plain(ItemStack stack) {
        return ItemStack.isSameItemSameComponents(stack, new ItemStack(stack.getItem()));
    }
}
