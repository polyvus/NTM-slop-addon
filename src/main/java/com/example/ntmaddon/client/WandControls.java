package com.example.ntmaddon.client;

import com.example.ntmaddon.item.ItemWormholeWand;
import com.example.ntmaddon.item.WormholeScroll;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

public final class WandControls {
    private long showUntil;

    private ItemStack held(Minecraft mc) {
        if (mc.thePlayer == null || mc.currentScreen != null) return null;
        ItemStack wand = mc.thePlayer.getHeldItem();
        return wand != null && wand.getItem() instanceof ItemWormholeWand ? wand : null;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void scroll(MouseEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (event.dwheel == 0 || held(mc) == null || !(GuiScreen.isShiftKeyDown() || mc.gameSettings.keyBindSneak.getIsKeyPressed())) return;
        event.setCanceled(true);
        WormholeScroll.send(event.dwheel, mc.thePlayer.inventory.currentItem);
        showUntil = Minecraft.getSystemTime() + 1400;
    }

    @SubscribeEvent public void overlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || Minecraft.getSystemTime() > showUntil) return;
        Minecraft mc = Minecraft.getMinecraft();
        ItemStack wand = held(mc);
        if (wand == null) return;
        String label = "Radius  " + ItemWormholeWand.radius(wand) + " blocks";
        mc.fontRenderer.drawStringWithShadow(label, (event.resolution.getScaledWidth() - mc.fontRenderer.getStringWidth(label))/2,
                event.resolution.getScaledHeight()/2 + 16, 0x85FFF2);
    }
}
