package com.example.ntmaddon.client;

import com.example.ntmaddon.integration.DudRepairIntegration;
import com.example.ntmaddon.integration.DudRepairState;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.StatCollector;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

/** Displays the same crosshair-side repair panel used by HBM IRepairable blocks. */
public class DudRepairOverlay {
    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Pre event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft.theWorld == null || minecraft.thePlayer == null) return;

        MovingObjectPosition hit = minecraft.objectMouseOver;
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
        if (!DudRepairIntegration.isDud(minecraft.theWorld.getBlock(hit.blockX, hit.blockY, hit.blockZ))) return;
        if (DudRepairState.isRepaired(minecraft.theWorld, hit.blockX, hit.blockY, hit.blockZ)) return;

        net.minecraft.item.ItemStack held = minecraft.thePlayer.getHeldItem();
        if (held == null || !DudRepairIntegration.isWeldingTool(held.getItem())) return;

        try {
            Class<?> overlay = Class.forName("com.hbm.blocks.ILookOverlay");
            Method printGeneric = overlay.getMethod("printGeneric", RenderGameOverlayEvent.Pre.class,
                    String.class, int.class, int.class, List.class);
            String title = StatCollector.translateToLocal("tile.crashed_bomb.name");
            int dudMetadata = minecraft.theWorld.getBlockMetadata(hit.blockX, hit.blockY, hit.blockZ);
            printGeneric.invoke(null, event, title, 0xffff00, 0x404000,
                    DudRepairIntegration.getRepairTooltip(held, dudMetadata));
        } catch (Exception ignored) {
            // Keep HBM optional; its standard overlay is available whenever the HBM client is present.
        }
    }
}
