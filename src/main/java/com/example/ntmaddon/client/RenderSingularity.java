package com.example.ntmaddon.client;

import com.example.ntmaddon.integration.SingularityIntegration;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL20;

/** Keep HBM's own renderer for non-drop sources and clients without shader support. */
public final class RenderSingularity extends CelestialRenderer {
    private static int program = -1;
    private static int timeLocation, tintLocation;
    private static final SingularityLens LENS = new SingularityLens();
    private final Render original;

    private RenderSingularity(Render original) {
        this.original = original;
        setRenderManager(RenderManager.instance);
    }

    @SuppressWarnings("unchecked")
    static void wrap(Class<? extends Entity> type) {
        RenderManager manager = RenderManager.instance;
        Render current = (Render) manager.entityRenderMap.get(type);
        if (current != null && !(current instanceof RenderSingularity)) {
            manager.entityRenderMap.put(type, new RenderSingularity(current));
        }
    }

    static void release() {
        LENS.release();
        if (program > 0) GL20.glDeleteProgram(program);
        program = -1;
    }

    @Override public void doRender(Entity entity, double x, double y, double z, float yaw, float partialTicks) {
        if (SingularityIntegration.isDropped(entity)) {
            if (program == -1) {
                program = loadShader("singularity");
                if (program > 0) {
                    timeLocation = GL20.glGetUniformLocation(program, "time");
                    tintLocation = GL20.glGetUniformLocation(program, "tint");
                    LENS.init(program);
                }
            }
            if (program > 0) {
                submit(entity, x, y, z, partialTicks);
                return;
            }
        }
        original.doRender(entity, x, y, z, yaw, partialTicks);
    }

    @Override protected void renderEffect(Entity entity, float partialTicks) {
        float extent = 4.5F * entity.getDataWatcher().getWatchableObjectFloat(16);
        if (extent <= 0) return;
        try {
            GL20.glUseProgram(program);
            LENS.capture(extent);
            GL20.glUniform1f(timeLocation, (entity.ticksExisted + partialTicks) / 20F);
            if (entity.getClass() == SingularityIntegration.vortex) {
                GL20.glUniform3f(tintLocation, 0.3F, 0.62F, 1F);
            } else if (entity.getClass() == SingularityIntegration.ragingVortex) {
                GL20.glUniform3f(tintLocation, 0.85F, 0.25F, 1F);
            } else {
                GL20.glUniform3f(tintLocation, 1F, 0.46F, 0.12F);
            }
            quad(extent);
        } finally {
            LENS.restore();
        }
    }
}
