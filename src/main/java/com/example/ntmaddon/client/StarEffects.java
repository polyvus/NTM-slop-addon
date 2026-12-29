package com.example.ntmaddon.client;

import com.example.ntmaddon.NTMAddon;
import com.example.ntmaddon.entity.EntityStar;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.gui.Gui;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.world.WorldEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;
import java.nio.IntBuffer;

public final class StarEffects {
    private static final ResourceLocation SPIN = new ResourceLocation(NTMAddon.MOD_ID, "neutron_spinning");
    private static final ResourceLocation RING = new ResourceLocation(NTMAddon.MOD_ID, "tinnitus");
    private static final FlashMuffle MUFFLE = new FlashMuffle();
    private static final int FLASH_MS = 4000, RING_MS = 6000;
    private static ISound ringing;
    private static long started = -1, lastFrame;
    private static boolean goggles, capture;
    private static int afterimage;

    // The mono loop has 24 accents spaced four ticks apart. Start on a beam maximum.
    public static ISound updatePulsar(EntityStar star, ISound current) {
        Minecraft mc = Minecraft.getMinecraft();
        SoundHandler sounds = mc.getSoundHandler();
        if (current != null && sounds.isSoundPlaying(current)) return current;
        if (mc.thePlayer == null || star.getDistanceSqToEntity(mc.thePlayer) > 32 * 32) return null;
        ISound sound = new PulsarLoop(star);
        sounds.playSound(sound);
        return sound;
    }

    private static final class PulsarLoop extends MovingSound {
        private final EntityStar star;

        PulsarLoop(EntityStar star) {
            super(SPIN);
            this.star = star;
            repeat = true;
            volume = 2F; // 32-block attenuation range. The sample itself is levelled before encoding.
            xPosF = (float) star.posX;
            yPosF = (float) star.centerY();
            zPosF = (float) star.posZ;
        }

        @Override public void update() {
            Minecraft mc = Minecraft.getMinecraft();
            donePlaying = star.isDead || star.isSupernova() || star.worldObj != mc.theWorld
                    || mc.thePlayer == null || star.getDistanceSqToEntity(mc.thePlayer) > 34 * 34;
        }
    }

    public static void flash() {
        Minecraft mc = Minecraft.getMinecraft();
        goggles = hasGoggles(mc.thePlayer);
        capture = !goggles;
        started = lastFrame = Minecraft.getSystemTime();
        SoundHandler sounds = mc.getSoundHandler();
        if (ringing != null) sounds.stopSound(ringing);
        MUFFLE.start(sounds);
        ringing = PositionedSoundRecord.func_147673_a(RING);
        sounds.playSound(ringing);
    }

    private static boolean hasGoggles(EntityPlayer player) {
        ItemStack helmet = player == null ? null : player.getCurrentArmor(3);
        if (helmet == null) return false;
        try {
            Class<?> items = Class.forName("com.hbm.items.ModItems");
            Item protection = (Item) items.getField("goggles").get(null);
            Item ash = (Item) items.getField("ashglasses").get(null);
            Item night = (Item) items.getField("night_vision").get(null);
            if (helmet.getItem() == protection || helmet.getItem() == ash || helmet.getItem() == night) return true;
            if (!helmet.hasTagCompound()) return false;
            // HBM's reader may prune invalid slots, so inspect a copy of the helmet.
            ItemStack[] mods = (ItemStack[]) Class.forName("com.hbm.handler.ArmorModHandler")
                    .getMethod("pryMods", ItemStack.class).invoke(null, helmet.copy());
            for (ItemStack mod : mods) {
                if (mod != null && (mod.getItem() == protection || mod.getItem() == ash || mod.getItem() == night)) return true;
            }
        } catch (ReflectiveOperationException ex) {
            FMLLog.warning("[NTM Addon] Could not inspect HBM goggles: %s", ex);
        }
        return false;
    }

    // Sample the world once before the HUD. The ghost stays still as the player turns.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void captureView(RenderWorldLastEvent event) {
        if (!capture) return;
        capture = false;
        releaseView();
        if (GL11.glGetInteger(GL13.GL_SAMPLE_BUFFERS) != 0 || GL11.glGetInteger(GL11.GL_READ_BUFFER) == GL11.GL_NONE) return;
        if (GLContext.getCapabilities().OpenGL30 && GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)
                != GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)) return;
        IntBuffer viewport = BufferUtils.createIntBuffer(16);
        GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
        int w = viewport.get(2), h = viewport.get(3), max = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE);
        if (w <= 0 || h <= 0 || w > max || h > max) return;
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            afterimage = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, afterimage);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glCopyTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, viewport.get(0), viewport.get(1), w, h, 0);
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previous);
        }
    }

    private static void releaseView() {
        if (afterimage != 0) GL11.glDeleteTextures(afterimage);
        afterimage = 0;
    }

    private static void ghost(float size, float opacity) {
        GL11.glColor4f(1, 1, 1, opacity);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0, 0); GL11.glVertex2f(-size, -size);
        GL11.glTexCoord2f(1, 0); GL11.glVertex2f( size, -size);
        GL11.glTexCoord2f(1, 1); GL11.glVertex2f( size,  size);
        GL11.glTexCoord2f(0, 1); GL11.glVertex2f(-size,  size);
        GL11.glEnd();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void overlay(TickEvent.RenderTickEvent event) {
        // Render after the world and hand even when F1 suppresses the entire HUD.
        if (started < 0 || event.phase != TickEvent.Phase.END) return;
        long now = Minecraft.getSystemTime();
        boolean paused = Minecraft.getMinecraft().isGamePaused();
        if (paused) started += now - lastFrame;
        lastFrame = now;
        if (paused) return;
        int elapsed = (int) (now - started);
        if (elapsed >= RING_MS) {
            reset();
            return;
        }
        MUFFLE.update(elapsed);
        if (elapsed >= FLASH_MS) {
            capture = false;
            releaseView();
            return;
        }
        // Full white, then a frozen double image that gives way to live motion.
        float progress = Math.max(0F, (elapsed - 1100F) / (FLASH_MS - 1100F));
        float strength = 1F - progress * progress * (3F - 2F * progress);
        int alpha = Math.round(255F * (goggles ? 0.16F * strength : strength * strength));
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_TRANSFORM_BIT | GL11.GL_TEXTURE_BIT);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            if (!goggles && !capture && afterimage != 0 && alpha < 255) {
                GL11.glEnable(GL11.GL_TEXTURE_2D);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, afterimage);
                GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                ghost(1F, 0.91F * strength);
                ghost(1F + strength * 0.032F, 0.36F * strength);
            }
            Gui.drawRect(-1, -1, 1, 1, (alpha << 24) | 0xFFFFFF);
        } finally {
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    @SubscribeEvent
    public void unload(WorldEvent.Unload event) {
        if (event.world.isRemote && started >= 0) reset();
    }

    private static void reset() {
        started = -1;
        capture = false;
        releaseView();
        MUFFLE.stop();
        if (ringing != null) Minecraft.getMinecraft().getSoundHandler().stopSound(ringing);
        ringing = null;
    }
}
