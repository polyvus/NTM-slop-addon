package com.example.ntmaddon.client;

import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.audio.SoundManager;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALCcontext;
import org.lwjgl.openal.EFX10;
import org.lwjgl.openal.EFXUtil;
import paulscode.sound.Library;
import paulscode.sound.SoundSystem;
import paulscode.sound.SoundSystemConfig;
import paulscode.sound.Source;
import paulscode.sound.libraries.ChannelLWJGLOpenAL;

/** A temporary filter on Minecraft's sources. Never edits the player's mixer settings. */
final class FlashMuffle {
    private final Map<Integer, Float> affected = new HashMap<Integer, Float>();
    private Library library;
    private ALCcontext context;
    private int filter;
    private int nextUpdate;

    void start(SoundHandler sounds) {
        stop();
        if (!AL.isCreated()) return;
        try {
            SoundManager manager = ReflectionHelper.getPrivateValue(SoundHandler.class, sounds,
                    "sndManager", "field_147694_f");
            SoundSystem system = ReflectionHelper.getPrivateValue(SoundManager.class, manager,
                    "sndSystem", "field_148620_e");
            if (system == null) return;
            synchronized (SoundSystemConfig.THREAD_SYNC) {
                library = ReflectionHelper.getPrivateValue(SoundSystem.class, system, "soundLibrary");
                if (library == null) return;
                context = AL.getContext();
                if (EFXUtil.isEfxSupported() && EFXUtil.isFilterSupported(EFX10.AL_FILTER_LOWPASS)) {
                    filter = EFX10.alGenFilters();
                    if (filter != 0) EFX10.alFilteri(filter, EFX10.AL_FILTER_TYPE, EFX10.AL_FILTER_LOWPASS);
                }
            }
            nextUpdate = 0;
            update(0);
        } catch (RuntimeException unavailable) {
            stop();
            FMLLog.warning("[NTM Addon] Supernova audio filter unavailable: %s", unavailable);
        }
    }

    void update(int elapsed) {
        if (library == null || elapsed < nextUpdate) return;
        nextUpdate = elapsed + 25;
        float recovery = Math.min(1F, Math.max(0F, (elapsed - 4500) / 1500F));
        recovery = recovery * recovery * (3F - 2F * recovery);
        synchronized (SoundSystemConfig.THREAD_SYNC) {
            if (!AL.isCreated() || AL.getContext() != context || library.getSources() == null) {
                stop();
                return;
            }
            if (filter != 0) {
                EFX10.alFilterf(filter, EFX10.AL_LOWPASS_GAIN, 0.23F + 0.77F * recovery);
                EFX10.alFilterf(filter, EFX10.AL_LOWPASS_GAINHF, 0.035F + 0.965F * recovery);
            }
            // Channels are recycled and new sounds can start during the flash.
            for (Source source : library.getSources().values()) {
                if (!(source.channel instanceof ChannelLWJGLOpenAL) || source.channel.attachedSource != source) continue;
                ChannelLWJGLOpenAL channel = (ChannelLWJGLOpenAL) source.channel;
                if (channel.ALSource == null) continue;
                int id = channel.ALSource.get(0);
                if (source.filenameURL != null && "ntm_addon:sounds/tinnitus.ogg".equals(source.filenameURL.getFilename())) {
                    Float previous = affected.remove(id);
                    if (previous != null) restore(id, previous);
                    continue;
                }
                if (!affected.containsKey(id)) affected.put(id, AL10.alGetSourcef(id, AL10.AL_MAX_GAIN));
                if (filter != 0) {
                    // OpenAL copies the filter parameters when assigning it to the source.
                    AL10.alSourcei(id, EFX10.AL_DIRECT_FILTER, filter);
                } else {
                    float limit = affected.get(id);
                    float quiet = 0.18F * Math.min(limit, AL10.alGetSourcef(id, AL10.AL_GAIN));
                    AL10.alSourcef(id, AL10.AL_MAX_GAIN, quiet + (limit - quiet) * recovery);
                }
            }
        }
    }

    private void restore(int id, float previous) {
        if (!AL10.alIsSource(id)) return;
        if (filter != 0) AL10.alSourcei(id, EFX10.AL_DIRECT_FILTER, 0);
        else AL10.alSourcef(id, AL10.AL_MAX_GAIN, previous);
    }

    void stop() {
        synchronized (SoundSystemConfig.THREAD_SYNC) {
            if (context != null && AL.isCreated() && AL.getContext() == context) {
                for (Map.Entry<Integer, Float> entry : affected.entrySet()) restore(entry.getKey(), entry.getValue());
                if (filter != 0) EFX10.alDeleteFilters(filter);
            }
            affected.clear();
            filter = 0;
            library = null;
            context = null;
        }
    }
}
