package com.nstut.economybounties.minecraft;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

public final class DefeatTargets {
    private DefeatTargets() { }

    public static boolean supported(EntityType<?> type) {
        // The dragon uses a separate death timer and loses the attacker's
        // attribution during its dying phase. Normal death checks cannot confirm it.
        // Breaking an armor stand bypasses the living death hook.
        return type != EntityType.ENDER_DRAGON && type != EntityType.ARMOR_STAND
                && DefaultAttributes.hasSupplier(type);
    }
}
