package com.example.ntmaddon.client;

import com.example.ntmaddon.entity.EntityDudPayload;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** Renders the falling dud with the matching HBM model and addon repaired texture sheet. */
@SideOnly(Side.CLIENT)
public class RenderDudPayload extends Render {
    @Override
    public void doRender(Entity entity, double x, double y, double z, float yaw, float partialTicks) {
        if (!(entity instanceof EntityDudPayload)) return;
        EntityDudPayload payload = (EntityDudPayload) entity;
        float pitch = payload.prevRotationPitch + (payload.rotationPitch - payload.prevRotationPitch) * partialTicks;
        GL11.glPushMatrix();
        GL11.glTranslated(x, y, z);
        GL11.glRotatef(yaw, 0, 1, 0);
        GL11.glRotatef(pitch, 1, 0, 0);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_CULL_FACE);
        RenderFixedDudItem.drawModel(payload.getDudMetadata());
        GL11.glPopMatrix();
    }

    @Override protected ResourceLocation getEntityTexture(Entity entity) { return null; }
}
