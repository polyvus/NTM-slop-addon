package com.example.ntmaddon.entity;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.management.PlayerManager;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.world.ChunkWatchEvent;
import net.minecraftforge.event.world.WorldEvent;

/** Subscribe the viewer to real terrain, block updates and tile descriptions around nearby exits. */
public final class WormholeChunks {
    public static final int RANGE = 3;
    private static final int DISTANCE = 48;
    private static WormholeChunks active;
    private final Map<EntityPlayerMP, View> views = new HashMap<EntityPlayerMP, View>();
    private final Method watcher, add, remove;

    // Forge 1.7 has no public per-player watch API. Use PlayerManager's own queue
    // so chunks are sent with the usual compression, throttling and update packets.
    private WormholeChunks() {
        watcher = ReflectionHelper.findMethod(PlayerManager.class, null,
                new String[]{"getOrCreateChunkWatcher", "func_72690_a"}, int.class, int.class, boolean.class);
        Class type = watcher.getReturnType();
        add = ReflectionHelper.findMethod(type, null, new String[]{"addPlayer", "func_73255_a"}, EntityPlayerMP.class);
        remove = ReflectionHelper.findMethod(type, null, new String[]{"removePlayer", "func_73252_b"}, EntityPlayerMP.class);
    }

    public static void register() {
        try {
            WormholeChunks handler = new WormholeChunks();
            MinecraftForge.EVENT_BUS.register(handler);
            FMLCommonHandler.instance().bus().register(handler);
            active = handler;
        } catch (RuntimeException incompatible) {
            FMLLog.warning("[NTM Addon] Extra wormhole chunk views unavailable: %s", incompatible);
        }
    }

    private static final class View {
        final PlayerManager manager;
        final PortalTracking tracking = new PortalTracking();
        final Set<ChunkCoordIntPair> extra = new HashSet<ChunkCoordIntPair>();
        final Set<ChunkCoordIntPair> pending = new HashSet<ChunkCoordIntPair>();
        int centerX, centerZ;
        View(PlayerManager manager) { this.manager = manager; }
    }

    private View viewFor(EntityPlayerMP player, PlayerManager manager) {
        View view = views.get(player);
        if (view == null || view.manager != manager) {
            if (view != null) release(player, view);
            view = new View(manager);
            views.put(player, view);
        }
        return view;
    }

    // The tracker refreshes every three ticks, but a mob can despawn on the
    // very first update after either it or the player crosses a distant link.
    static void crossed(EntityWormhole from, Entity traveler) {
        if (active == null || !(from.worldObj instanceof WorldServer)) return;
        WorldServer world = (WorldServer)from.worldObj;
        if (traveler instanceof EntityPlayerMP) {
            EntityPlayerMP player = (EntityPlayerMP)traveler;
            if (from.getDistanceSqToEntity(player) < 32*32) return;
            View view = active.viewFor(player, world.getPlayerManager());
            for (Object value : world.getEntitiesWithinAABB(EntityLiving.class,
                    from.boundingBox.expand(DISTANCE,DISTANCE,DISTANCE))) {
                view.tracking.arrive(player, (EntityLiving)value);
            }
        } else if (traveler instanceof EntityLiving) {
            for (Object value : world.playerEntities) {
                if (!(value instanceof EntityPlayerMP)) continue;
                EntityPlayerMP player = (EntityPlayerMP)value;
                if (!player.isDead && from.boundingBox.intersectsWith(player.boundingBox.expand(DISTANCE,DISTANCE,DISTANCE)))
                    active.viewFor(player, world.getPlayerManager()).tracking.arrive(player, (EntityLiving)traveler);
            }
        }
    }

    // Set the transient flag just before AI, after chunk unloads and spawning.
    // Always restore it at world tick end, before the next autosave.
    @SubscribeEvent public void living(LivingEvent.LivingUpdateEvent event) {
        if (!(event.entityLiving instanceof EntityLiving) || event.entityLiving.worldObj.isRemote
                || views.isEmpty()) return;
        EntityLiving mob = (EntityLiving)event.entityLiving;
        if (mob.isDead || mob.isNoDespawnRequired()) return;
        for (Map.Entry<EntityPlayerMP, View> entry : views.entrySet()) {
            EntityPlayerMP player = entry.getKey();
            if (player.worldObj != mob.worldObj || player.isDead) continue;
            PortalTracking tracking = entry.getValue().tracking;
            if (tracking.inView(mob)) {
                tracking.keepActive(player, mob);
                return;
            }
        }
    }

    @SubscribeEvent public void sync(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        for (Map.Entry<EntityPlayerMP, View> entry : views.entrySet()) {
            View view = entry.getValue();
            view.tracking.sync(entry.getKey(), view.manager);
        }
    }

    @SubscribeEvent public void sent(ChunkWatchEvent.Watch event) {
        View view = views.get(event.player);
        if (view != null) view.pending.remove(event.chunk);
    }

    // Forge normally requires a 32-block margin for an entity tick. At the
    // edge of a remote view, allow watched mobs with loaded neighbours only.
    @SubscribeEvent public void canUpdate(EntityEvent.CanUpdate event) {
        Entity e = event.entity;
        if (!(e instanceof EntityLivingBase) || e.worldObj.isRemote || e.isDead || !e.addedToChunk) return;
        for (View view : views.values()) {
            if (!view.tracking.observes(e)) continue;
            int x = (int)Math.floor(e.posX), z = (int)Math.floor(e.posZ);
            if (e.worldObj.checkChunksExist(x-2,0,z-2,x+2,0,z+2)) event.canUpdate = true;
            return;
        }
    }

    @SubscribeEvent public void tick(TickEvent.WorldTickEvent event) {
        if (!(event.world instanceof WorldServer)) return;
        WorldServer world = (WorldServer) event.world;
        PlayerManager manager = world.getPlayerManager();
        if (event.phase == TickEvent.Phase.START) {
            for (Object viewer : world.playerEntities) {
                View view = views.get(viewer);
                if (view != null && view.manager == manager) view.tracking.beginTick((EntityPlayerMP)viewer);
            }
            return;
        }
        Iterator<Map.Entry<EntityPlayerMP, View>> it = views.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<EntityPlayerMP, View> entry = it.next();
            EntityPlayerMP player = entry.getKey();
            if (entry.getValue().manager != manager) continue;
            entry.getValue().tracking.endTick();
            if (player.isDead || !world.playerEntities.contains(player)) {
                release(player, entry.getValue());
                it.remove();
            }
        }
        boolean refresh = world.getTotalWorldTime() % 3 == 0;
        for (Object value : world.playerEntities) {
            if (!(value instanceof EntityPlayerMP)) continue;
            EntityPlayerMP player = (EntityPlayerMP) value;
            if (player.isDead) continue;
            View view = views.get(player);
            // During a teleport the physical player moves before PlayerManager
            // hands over its watches. Keep the preloaded destination until then.
            if (Math.abs(player.posX-player.managedPosX) > 16 || Math.abs(player.posZ-player.managedPosZ) > 16) continue;
            if (!refresh && (view == null || (view.centerX == ((int)player.managedPosX >> 4)
                    && view.centerZ == ((int)player.managedPosZ >> 4)))) continue;
            List<EntityWormhole> mouths = world.getEntitiesWithinAABB(EntityWormhole.class,
                    player.boundingBox.expand(DISTANCE, DISTANCE, DISTANCE));
            if (mouths.isEmpty() && !views.containsKey(player)) continue;
            update(player, manager, mouths);
        }
    }

    private void update(final EntityPlayerMP player, PlayerManager manager, List<EntityWormhole> mouths) {
        View view = viewFor(player, manager);
        int normal = ReflectionHelper.getPrivateValue(PlayerManager.class, manager, "playerViewRadius", "field_72698_e");
        int px = (int) player.managedPosX >> 4, pz = (int) player.managedPosZ >> 4;
        view.centerX = px;
        view.centerZ = pz;
        Collections.sort(mouths, new Comparator<EntityWormhole>() {
            public int compare(EntityWormhole a, EntityWormhole b) {
                return Double.compare(player.getDistanceSqToEntity(a), player.getDistanceSqToEntity(b));
            }
        });
        List<EntityWormhole> destinations = new ArrayList<EntityWormhole>(mouths.subList(0, Math.min(2, mouths.size())));
        // Reserve one smaller, second-hop view for a mouth visible through a remote exit.
        if (player.worldObj instanceof WorldServer) {
            EntityWormhole nested = null;
            double closest = 32 * 32;
            for (EntityWormhole source : destinations) {
                double x = source.exitX()+0.5, y = source.exitY(), z = source.exitZ()+0.5;
                net.minecraft.util.AxisAlignedBB box = net.minecraft.util.AxisAlignedBB.getBoundingBox(x-32,y-32,z-32,x+32,y+32,z+32);
                for (Object value : player.worldObj.getEntitiesWithinAABB(EntityWormhole.class, box)) {
                    EntityWormhole child = (EntityWormhole) value;
                    double d = child.getDistanceSq(x,y,z);
                    if (child.isDead || destinations.contains(child) || d < 0.01 || d >= closest) continue;
                    nested = child;
                    closest = d;
                }
            }
            if (nested != null) destinations.add(nested);
            view.tracking.collect(player, manager, destinations);
        }
        Set<ChunkCoordIntPair> wanted = new LinkedHashSet<ChunkCoordIntPair>();
        // Include the vanilla part of the footprint too. An exit can straddle
        // the edge of the normal view and the edge of the server tick area.
        Set<ChunkCoordIntPair> footprint = new LinkedHashSet<ChunkCoordIntPair>();
        for (int ring = 0; ring <= RANGE; ring++) for (int i = 0; i < destinations.size(); i++) {
            if (i >= Math.min(2,mouths.size()) && ring > 2) continue;
            EntityWormhole mouth = destinations.get(i);
            if (mouth.isDead || Math.abs((long) mouth.exitX()) >= 30000000 || Math.abs((long) mouth.exitZ()) >= 30000000) continue;
            for (int dx = -ring; dx <= ring; dx++) for (int dz = -ring; dz <= ring; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                int x = (mouth.exitX() >> 4) + dx, z = (mouth.exitZ() >> 4) + dz;
                ChunkCoordIntPair c = new ChunkCoordIntPair(x,z);
                footprint.add(c);
                if (Math.abs(x-px) > normal || Math.abs(z-pz) > normal) wanted.add(c);
            }
        }
        Iterator<ChunkCoordIntPair> it = view.extra.iterator();
        while (it.hasNext()) {
            ChunkCoordIntPair c = it.next();
            // The main view takes ownership as soon as the player walks into range.
            if (wanted.contains(c)) continue;
            if (Math.abs(c.chunkXPos-px) > normal || Math.abs(c.chunkZPos-pz) > normal) change(player, manager, c, false);
            it.remove();
            view.pending.remove(c);
        }
        int budget = 12;
        for (ChunkCoordIntPair c : wanted) {
            if (!view.extra.contains(c)) {
                if (budget-- <= 0) break;
                if (change(player, manager, c, true)) {
                    view.extra.add(c);
                    view.pending.add(c);
                }
            } else if (view.pending.contains(c) && !player.loadedChunks.contains(c)
                    && player.worldObj.getChunkProvider().chunkExists(c.chunkXPos,c.chunkZPos)) {
                // Vanilla re-sorts its queue on movement and drops unsent distant entries.
                player.loadedChunks.add(c);
            }
        }
        // Send the newly distant opening before the hundreds of surrounding
        // chunks queued by a long crossing. Keep the centre-first ring order.
        if (!destinations.isEmpty() && !view.pending.isEmpty()) {
            EntityWormhole nearest = destinations.get(0);
            int index = 0;
            for (ChunkCoordIntPair c : wanted) {
                if (Math.abs(c.chunkXPos-(nearest.exitX() >> 4)) > 1 || Math.abs(c.chunkZPos-(nearest.exitZ() >> 4)) > 1) continue;
                if (view.pending.contains(c) && player.loadedChunks.remove(c)) player.loadedChunks.add(index++, c);
            }
        }
        prepareQueued(player, manager.getWorldServer(), footprint);
        if (destinations.isEmpty()) views.remove(player);
    }

    // EntityPlayerMP only sends chunks after Chunk.func_150802_k() is true.
    // A watch loads a chunk but does not tick it outside the active radius.
    // Run vanilla's readiness/lighting step, never set the ready flags by hand.
    private void prepareQueued(EntityPlayerMP player, WorldServer world, Set<ChunkCoordIntPair> footprint) {
        if (player.loadedChunks.isEmpty() || footprint.isEmpty()) return;
        int budget = 12;
        Set<ChunkCoordIntPair> queued = new HashSet<ChunkCoordIntPair>(player.loadedChunks);
        for (ChunkCoordIntPair c : footprint) {
            if (!queued.contains(c) || !world.getChunkProvider().chunkExists(c.chunkXPos,c.chunkZPos)) continue;
            Chunk chunk = world.getChunkFromChunkCoords(c.chunkXPos,c.chunkZPos);
            if (!chunk.isChunkLoaded || chunk.isEmpty() || chunk.func_150802_k() || !chunk.isTerrainPopulated) continue;
            int x = c.chunkXPos << 4, z = c.chunkZPos << 4;
            if (!chunk.isLightPopulated && !world.checkChunksExist(x-1,0,z-1,x+16,0,z+16)) continue;
            chunk.func_150804_b(false);
            if (--budget == 0) break;
        }
    }

    private boolean change(EntityPlayerMP player, PlayerManager manager, ChunkCoordIntPair c, boolean subscribe) {
        try {
            Object instance = watcher.invoke(manager, c.chunkXPos, c.chunkZPos, subscribe);
            if (instance != null) (subscribe ? add : remove).invoke(instance, player);
            return instance != null;
        } catch (ReflectiveOperationException ex) {
            FMLLog.warning("[NTM Addon] Cannot change wormhole chunk view: %s", ex);
            return false;
        }
    }

    private void release(EntityPlayerMP player, View view) {
        if (view == null) return;
        view.tracking.release(player);
        for (ChunkCoordIntPair c : view.extra) change(player, view.manager, c, false);
    }

    @SubscribeEvent public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.player instanceof EntityPlayerMP) release((EntityPlayerMP) event.player, views.remove(event.player));
    }

    @SubscribeEvent public void unload(WorldEvent.Unload event) {
        if (event.world.isRemote) return;
        Iterator<View> it = views.values().iterator();
        while (it.hasNext()) {
            View view = it.next();
            if (view.manager.getWorldServer() != event.world) continue;
            view.tracking.endTick();
            it.remove();
        }
    }
}
