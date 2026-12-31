package com.example.ntmaddon.client;

import com.example.ntmaddon.NTMAddon;
import com.example.ntmaddon.integration.SingularityIntegration;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.WorldEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

/** Late, depth-tested pass shared by stellar surfaces, coronas and black hole lenses. */
public abstract class CelestialRenderer extends Render {
    private static final List<PendingDraw> pending = new ArrayList<PendingDraw>();

    // Keep RenderManager's interpolated, camera-relative coordinates for this pass.
    private static final class PendingDraw implements Comparable<PendingDraw> {
        final CelestialRenderer renderer;
        final Entity entity;
        final double x, y, z, distanceSq;

        PendingDraw(CelestialRenderer renderer, Entity entity, double x, double y, double z) {
            this.renderer = renderer;
            this.entity = entity;
            this.x = x;
            this.y = y;
            this.z = z;
            distanceSq = x * x + y * y + z * z;
        }

        @Override public int compareTo(PendingDraw other) {
            return Double.compare(other.distanceSq, distanceSq);
        }
    }

    public static void register() {
        Hooks hooks = new Hooks();
        MinecraftForge.EVENT_BUS.register(hooks);
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager()).registerReloadListener(hooks);
    }

    public static final class Hooks implements IResourceManagerReloadListener {
        // Forge installs queued entity renderers after mod initialization.
        @SubscribeEvent
        public void onWorldLoad(WorldEvent.Load event) {
            if (!event.world.isRemote || SingularityIntegration.blackHole == null) return;
            RenderSingularity.wrap(SingularityIntegration.blackHole);
            RenderSingularity.wrap(SingularityIntegration.vortex);
            RenderSingularity.wrap(SingularityIntegration.ragingVortex);
        }

        // Water and translucent entities render after the normal entity pass.
        // Compose far to near so each lens captures the scene behind it.
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void renderLast(RenderWorldLastEvent event) {
            LiveWormholeView.beginFrame(event.partialTicks);
            if (pending.isEmpty()) return;
            try {
                if (pending.size() > 1) Collections.sort(pending);
                for (PendingDraw body : pending) {
                    if (!body.entity.isDead && body.entity.worldObj == Minecraft.getMinecraft().theWorld) {
                        body.renderer.draw(body.entity, body.x, body.y, body.z, event.partialTicks);
                    }
                }
            } finally {
                pending.clear();
            }
        }

        @SubscribeEvent
        public void onWorldUnload(WorldEvent.Unload event) {
            if (event.world.isRemote) {
                pending.clear();
                WormholeView.release();
                LiveWormholeView.release();
            }
        }

        @Override public void onResourceManagerReload(IResourceManager resources) {
            pending.clear();
            RenderSingularity.release();
            RenderStar.release();
            RenderWormhole.release();
        }
    }

    protected static int loadShader(String name) {
        if (!GLContext.getCapabilities().OpenGL21) return 0;
        try {
            ResourceLocation file = new ResourceLocation(NTMAddon.MOD_ID, "shaders/" + name);
            Class<?> loader = Class.forName("com.hbm.render.shader.ShaderManager");
            Object shader = loader.getMethod("loadShader", ResourceLocation.class).invoke(null, file);
            return (Integer) shader.getClass().getMethod("getShaderId").invoke(shader);
        } catch (ReflectiveOperationException ex) {
            FMLLog.warning("[NTM Addon] Could not load %s shader: %s", name, ex);
            return 0;
        }
    }

    protected final void submit(Entity entity, double x, double y, double z, float partialTicks) {
        if (LiveWormholeView.active() || MinecraftForgeClient.getRenderPass() < 0) {
            draw(entity, x, y, z, partialTicks);
        } else {
            pending.add(new PendingDraw(this, entity, x, y, z));
        }
    }

    protected final void draw(Entity entity, double x, double y, double z, float partialTicks) {
        int previous = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(x, y, z);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDepthMask(false);
            renderEffect(entity, partialTicks);
        } finally {
            GL20.glUseProgram(previous);
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    protected abstract void renderEffect(Entity entity, float partialTicks);

    protected static void quad(float extent) {
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(-extent, -extent);
        GL11.glVertex2f(extent, -extent);
        GL11.glVertex2f(extent, extent);
        GL11.glVertex2f(-extent, extent);
        GL11.glEnd();
    }

    @Override protected ResourceLocation getEntityTexture(Entity entity) { return null; }
}
