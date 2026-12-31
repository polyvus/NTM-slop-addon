package com.example.ntmaddon.registry;

import com.example.ntmaddon.NTMAddon;
import com.example.ntmaddon.entity.EntityDudDeliveryPlane;
import com.example.ntmaddon.entity.EntityDudPayload;
import com.example.ntmaddon.entity.EntityStar;
import com.example.ntmaddon.entity.EntityWormhole;

public final class EntityRegistry {
    private EntityRegistry() { }

    public static void register() {
        cpw.mods.fml.common.registry.EntityRegistry.registerModEntity(EntityDudDeliveryPlane.class,
                "dud_delivery_plane", 1,
                NTMAddon.instance, 160, 2, true);
        cpw.mods.fml.common.registry.EntityRegistry.registerModEntity(EntityDudPayload.class,
                "dud_payload", 2,
                NTMAddon.instance, 160, 1, true);
        cpw.mods.fml.common.registry.EntityRegistry.registerModEntity(EntityStar.class,
                "star", 3, NTMAddon.instance, 160, 100, false);
        cpw.mods.fml.common.registry.EntityRegistry.registerModEntity(EntityWormhole.class,
                "wormhole", 4, NTMAddon.instance, 96, 100, false);
    }
}
