package com.example.ntmaddon.item;

import com.example.ntmaddon.NTMAddon;
import net.minecraft.block.Block;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;

public class ItemBlockRepairedDud extends ItemBlock {
    public ItemBlockRepairedDud(Block block) {
        super(block);
        setHasSubtypes(true);
    }

    @Override public int getMetadata(int damage) { return damage & 3; }
    @Override public String getUnlocalizedName(ItemStack stack) {
        return "tile." + NTMAddon.MOD_ID + ".fixed_dud";
    }
}
