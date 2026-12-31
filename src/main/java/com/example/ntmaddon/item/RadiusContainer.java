package com.example.ntmaddon.item;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;

public final class RadiusContainer extends Container {
    private final ItemStack wand;

    public RadiusContainer(EntityPlayer player) { wand = player.getHeldItem(); }

    @Override public boolean canInteractWith(EntityPlayer player) {
        return wand != null && wand == player.getHeldItem() && wand.getItem() instanceof ItemWormholeWand;
    }

    // Vanilla window button packets are routed to this container on the server.
    @Override public boolean enchantItem(EntityPlayer player, int id) {
        if (!canInteractWith(player) || id < ItemWormholeWand.MIN_STEPS || id > ItemWormholeWand.MAX_STEPS) return false;
        ItemWormholeWand.setRadius(wand, player, id);
        return true;
    }
}
