package com.example.ntmaddon.registry;

import com.example.ntmaddon.block.BlockRepairedDud;
import com.example.ntmaddon.item.ItemBlockRepairedDud;
import cpw.mods.fml.common.registry.GameRegistry;

public final class BlockRegistry {
    public static BlockRepairedDud repairedDud;

    private BlockRegistry() { }

    public static void register() {
        repairedDud = new BlockRepairedDud();
        GameRegistry.registerBlock(repairedDud, ItemBlockRepairedDud.class, "repaired_dud");
    }
}
