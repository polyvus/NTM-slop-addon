package com.example.ntmaddon.client;

import com.example.ntmaddon.integration.DudDeliveryIntegration;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.RenderHandEvent;

/** Keep HBM's ItemRenderFlaregun animation and change only the shell on its shared model sheet. */
public final class DudFlareReload implements IResourceManagerReloadListener {
    private static final ResourceLocation GUN = new ResourceLocation("hbm", "textures/models/weapons/flaregun.png");
    private static final ResourceLocation AMMO = new ResourceLocation("ntm_addon", "textures/items/ammo_dud_delivery.png");
    private Map<ResourceLocation, ITextureObject> textures;
    private DynamicTexture blackShell;
    private ITextureObject original;
    private boolean swapped, disabled;

    public DudFlareReload() {
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager()).registerReloadListener(this);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void beforeHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (disabled || swapped || mc.thePlayer == null) return;
        try {
            if (!DudDeliveryIntegration.showsDudFlare(mc.thePlayer.getHeldItem(), mc.thePlayer)) return;
            if (blackShell == null) {
                textures = ReflectionHelper.getPrivateValue(TextureManager.class, mc.getTextureManager(),
                        "mapTextureObjects", "field_110585_a");
                blackShell = createTexture(mc.getResourceManager());
            }
            original = textures.put(GUN, blackShell);
            swapped = true;
        } catch (Exception error) {
            disabled = true;
            FMLLog.warning("[NTM Addon] Using standard flare gun texture: %s", error);
        }
    }

    // HBM cancels this event after rendering the hand at NORMAL priority.
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void afterHand(RenderHandEvent event) {
        if (!swapped) return;
        if (original == null) textures.remove(GUN);
        else textures.put(GUN, original);
        swapped = false;
        original = null;
    }

    @Override
    public void onResourceManagerReload(IResourceManager resources) {
        if (blackShell != null) blackShell.deleteGlTexture();
        blackShell = null;
        disabled = false;
    }

    private static DynamicTexture createTexture(IResourceManager resources) throws IOException {
        BufferedImage model = read(resources, GUN);
        BufferedImage icon = read(resources, AMMO);
        int body = icon.getRGB(icon.getWidth() * 7 / 16, icon.getHeight() * 9 / 16);
        int rim = icon.getRGB(icon.getWidth() * 7 / 16, icon.getHeight() * 10 / 16);
        // X5896 flaregun.obj's Flare UVs span x=10..63, y=205..252 on a 400x300 sheet.
        // Leave the metallic primer and all non-shell parts untouched.
        for (int y = 205 * model.getHeight() / 300; y < 253 * model.getHeight() / 300; y++) {
            for (int x = 10 * model.getWidth() / 400; x < 64 * model.getWidth() / 400; x++) {
                int color = model.getRGB(x, y);
                if (color == 0xFFA32323) model.setRGB(x, y, body);
                if (color == 0xFF821A1A) model.setRGB(x, y, rim);
            }
        }
        return new DynamicTexture(model);
    }

    private static BufferedImage read(IResourceManager resources, ResourceLocation location) throws IOException {
        InputStream input = resources.getResource(location).getInputStream();
        try {
            return ImageIO.read(input);
        } finally {
            input.close();
        }
    }
}
