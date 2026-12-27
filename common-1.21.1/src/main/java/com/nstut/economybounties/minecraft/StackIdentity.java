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
        boolean owner = server.isSingleplayer() && server.isSingleplayerOwner(player.getGameProfile());
        if (owner) {
            // The integrated host loads Data.Player from level.dat before standalone playerdata.
            file = server.getWorldPath(LevelResource.LEVEL_DATA_FILE);
            server.saveEverything(true, false, false);
        } else {
            server.getPlayerList().saveAll();
        }
        try {
            var saved = NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            if (owner) saved = saved.getCompound("Data").getCompound("Player");
            if (!saved.getList("Tags", net.minecraft.nbt.Tag.TAG_STRING).contains(StringTag.valueOf(marker)))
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
