package com.example.ntmaddon.client;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** Delegates to HBM's own B-29 bomber renderer so model, texture, and pose match Atom airstrikes. */
@SideOnly(Side.CLIENT)
public class RenderDudDeliveryPlane extends Render {
    private static final String[] TEXTURE_FIELDS = {
            "b29_0_tex", "b29_1_tex", "b29_2_tex", "b29_3_tex"
    };

    @Override
    public void doRender(Entity entity, double x, double y, double z, float yaw, float partialTicks) {
        int style = entity.getDataWatcher().getWatchableObjectByte(16);
        if (style < 5 || style > 8) style = 5;
        int textureIndex = style - 5;
        Object model = getHbmModel("b29");
        ResourceLocation texture = getHbmTexture(TEXTURE_FIELDS[textureIndex]);
        if (model == null || texture == null) return;

        GL11.glPushMatrix();
        GL11.glTranslatef((float) x, (float) y, (float) z);
        float renderYaw = entity.prevRotationYaw + (entity.rotationYaw - entity.prevRotationYaw) * partialTicks - 90.0F;
        GL11.glRotatef(renderYaw, 0.0F, 1.0F, 0.0F);
        GL11.glRotatef(90.0F, 0.0F, 0.0F, 1.0F);
        float renderPitch = entity.prevRotationPitch + (entity.rotationPitch - entity.prevRotationPitch) * partialTicks;
        GL11.glRotatef(renderPitch, 0.0F, 0.0F, 1.0F);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_CULL_FACE);
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        float bank = (float) Math.sin((entity.ticksExisted + partialTicks) * 0.05D) * 10.0F;
        GL11.glRotatef(bank, 1.0F, 0.0F, 0.0F);
        GL11.glScalef(9.67742F, 9.67742F, 9.67742F);
        GL11.glRotatef(180.0F, 0.0F, 1.0F, 0.0F);
        GL11.glEnable(GL11.GL_CULL_FACE);
        renderModel(model);
        GL11.glPopMatrix();
    }

    private static Object getHbmModel(String name) {
        try { return Class.forName("com.hbm.main.ResourceManager").getField(name).get(null); }
        catch (Exception ignored) { return null; }
    }

    private static ResourceLocation getHbmTexture(String name) {
        try { return (ResourceLocation) Class.forName("com.hbm.main.ResourceManager").getField(name).get(null); }
        catch (Exception ignored) { return null; }
    }

    private static void renderModel(Object model) {
        try { Method renderAll = model.getClass().getMethod("renderAll"); renderAll.invoke(model); }
        catch (Exception ignored) { }
    }

    @Override
    protected ResourceLocation getEntityTexture(Entity entity) { return null; }
}
