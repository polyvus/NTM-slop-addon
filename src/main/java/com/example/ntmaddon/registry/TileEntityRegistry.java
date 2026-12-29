package com.example.ntmaddon.registry;

import com.example.ntmaddon.integration.RepairedDudTileEntity;
import cpw.mods.fml.common.registry.GameRegistry;

public final class TileEntityRegistry {
    private TileEntityRegistry() { }

    public static void register() {
        GameRegistry.registerTileEntity(RepairedDudTileEntity.class, "ntm_addon_repaired_dud");
    }
}
