package com.nstut.economybounties.client;

import com.nstut.openui.api.Ui;
import com.nstut.openui.controls.IconWidget;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Map;

/** Renders native inventory sprites for vanilla and modded item IDs. */
final class OrderItemIcons {
    private static final Map<String, net.minecraft.world.item.Item> ITEMS = new HashMap<>();

    private OrderItemIcons() { }

    // Index the registry once. Never retain arbitrary text from the custom ID editor.
    private static net.minecraft.world.item.Item lookup(String id) {
        if (ITEMS.isEmpty()) {
            for (var item : BuiltInRegistries.ITEM)
                ITEMS.put(BuiltInRegistries.ITEM.getKey(item).toString(), item);
        }
        return ITEMS.getOrDefault(id, Items.AIR);
    }

    static boolean known(String id) { return lookup(id) != Items.AIR; }

    static String name(String id) {
        var item = lookup(id);
        return item == Items.AIR ? id : new ItemStack(item).getHoverName().getString();
    }

    static IconWidget icon(String id) {
        return Ui.icon(new ItemStack(known(id) ? lookup(id) : Items.BARRIER)).size(16);
    }
}
