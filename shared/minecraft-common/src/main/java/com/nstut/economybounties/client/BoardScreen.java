package com.nstut.economybounties.client;

import com.nstut.economybounties.board.BoardScreenKeyPolicy;
import com.nstut.openui.minecraft.UiScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Adapter for the version-specific key event signature. */
abstract class BoardScreen extends UiScreen {
    BoardScreen(Component title) { super(title); }

    static String dimensionId(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> key) {
        return key.location().toString();
    }

    static String playerName(net.minecraft.client.multiplayer.PlayerInfo player) {
        return player.getProfile().getName();
    }

    abstract boolean boardShortcut(int key, int modifiers);

    /**
     * UiScreen has no inventory menu, so it does not close on the inventory
     * key by default. Mirror Economy Market's focus/overlay ownership rule:
     * E closes the board only when no text editor or modal owns the key.
     * Escape continues through OpenUI's normal dismiss/close pipeline.
     */
    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        boolean inventoryKey = Minecraft.getInstance().options.keyInventory.matches(key, scanCode);
        if (!inventoryKey && boardShortcut(key, modifiers)) return true;
        if (!inventoryKey) return super.keyPressed(key, scanCode, modifiers);
        var ui = uiRuntime();
        boolean typing = ui != null && ui.hasTextInputFocus();
        boolean blocking = ui != null && ui.overlays().hasBlockingOverlay();
        if (BoardScreenKeyPolicy.closeOnInventoryKey(inventoryKey, typing, blocking)) {
            onClose();
            return true;
        }
        if (ui != null) ui.keyPressed(key, scanCode, modifiers);
        return true;
    }
}
