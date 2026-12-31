package com.example.ntmaddon.client;

import com.example.ntmaddon.item.ItemWormholeWand;
import com.example.ntmaddon.item.RadiusContainer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.entity.player.EntityPlayer;

public final class RadiusScreen extends GuiContainer {
    private int size;

    public RadiusScreen(EntityPlayer player) {
        super(new RadiusContainer(player));
        size = Math.round(ItemWormholeWand.radius(player.getHeldItem()) * 2);
        xSize = 196;
        ySize = 108;
    }

    @Override public void initGui() {
        super.initGui();
        buttonList.clear();
        buttonList.add(new GuiButton(0, guiLeft + 14, guiTop + 38, 30, 20, "-"));
        buttonList.add(new GuiButton(1, guiLeft + 152, guiTop + 38, 30, 20, "+"));
        buttonList.add(new GuiButton(2, guiLeft + 38, guiTop + 74, 120, 20, "Apply to wand"));
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == 2) {
            mc.playerController.sendEnchantPacket(inventorySlots.windowId, size);
            mc.thePlayer.closeScreen();
        } else size = Math.max(ItemWormholeWand.MIN_STEPS, Math.min(ItemWormholeWand.MAX_STEPS,
                size + (button.id == 0 ? -1 : 1)));
    }

    @Override protected void drawGuiContainerBackgroundLayer(float t, int x, int y) {
        drawRect(guiLeft, guiTop, guiLeft + xSize, guiTop + ySize, 0xF0101823);
        drawRect(guiLeft, guiTop, guiLeft + xSize, guiTop + 2, 0xFF63E4DC);
        drawCenteredString(fontRendererObj, "Wormhole radius", width / 2, guiTop + 15, 0xFFFFFF);
        drawCenteredString(fontRendererObj, size * 0.5F + " blocks", width / 2, guiTop + 44, 0x63E4DC);
    }
}
