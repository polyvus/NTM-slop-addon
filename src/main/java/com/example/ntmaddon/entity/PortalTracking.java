package com.example.ntmaddon.entity;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.EntityTracker;
import net.minecraft.entity.EntityTrackerEntry;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S18PacketEntityTeleport;
import net.minecraft.network.play.server.S19PacketEntityHeadLook;
import net.minecraft.server.management.PlayerManager;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.IntHashMap;
import net.minecraft.world.WorldServer;

/** Chunk watches alone don't subscribe a player to distant entity updates. */
final class PortalTracking {
    private final Set<EntityTrackerEntry> remote = new HashSet<EntityTrackerEntry>();
    private final Set<EntityTrackerEntry> wanted = new HashSet<EntityTrackerEntry>();

    private final List<AxisAlignedBB> exits = new ArrayList<AxisAlignedBB>(3);
    private final Set<Entity> observed = new HashSet<Entity>();
    private final Map<Entity, Double> weights = new HashMap<Entity, Double>();

    private static final Field PERSISTENT = ReflectionHelper.findField(EntityLiving.class,
            "persistenceRequired", "field_82179_bU");
    private final Map<EntityLiving, ItemStack[]> temporary = new HashMap<EntityLiving, ItemStack[]>();
    private final Set<EntityLiving> alreadyNamed = new HashSet<EntityLiving>();

    boolean observes(Entity entity) { return observed.contains(entity); }

    void arrive(EntityPlayerMP viewer, EntityLiving mob) {
        observed.add(mob);
        if (skipDistant(viewer)) extendRange(viewer, mob);
    }

    boolean inView(EntityLiving mob) {
        if (observed.contains(mob)) return true;
        // A newly loaded mob can run its first AI step between scans.
        for (AxisAlignedBB box : exits)
            if (box.intersectsWith(mob.boundingBox)) return true;
        return false;
    }

    // Vanilla uses physical player distance for both despawning and the idle
    // counter that disables wandering. Its no-despawn path resets that counter.
    // Borrow it for the current tick only, including the first tick across.
    void keepActive(EntityPlayerMP viewer, EntityLiving mob) {
        if (viewer.getDistanceSqToEntity(mob) < 32*32) return;
        if (mob.hasCustomNameTag()) alreadyNamed.add(mob);
        ItemStack[] equipment = mob.canPickUpLoot() ? mob.getLastActiveItems() : null;
        temporary.put(mob, equipment == null ? null : equipment.clone());
        mob.func_110163_bv();
    }

    // OptiFine's integrated server skips living updates outside the player's
    // render range, independently of the chunk watch. Extend only the watched
    // mobs' distance test for this world tick. Vanilla still runs the AI once.
    private boolean skipDistant(EntityPlayerMP viewer) {
        return viewer.worldObj.playerEntities.size() == 1
                && viewer.worldObj.getClass().getName().endsWith("WorldServerOF");
    }

    void beginTick(EntityPlayerMP viewer) {
        if (!skipDistant(viewer)) return;
        for (Entity mob : observed) {
            if (!mob.isDead && mob.worldObj == viewer.worldObj) extendRange(viewer, mob);
        }
    }

    private void extendRange(EntityPlayerMP viewer, Entity mob) {
        double distance = Math.sqrt(viewer.getDistanceSqToEntity(mob));
        double range = mob.boundingBox.getAverageEdgeLength() * 64;
        if (range <= 0 || range * mob.renderDistanceWeight > distance) return;
        if (!weights.containsKey(mob)) weights.put(mob, mob.renderDistanceWeight);
        mob.renderDistanceWeight = (distance + 1) / range;
    }

    void endTick() {
        for (Map.Entry<Entity, Double> entry : weights.entrySet())
            entry.getKey().renderDistanceWeight = entry.getValue();
        weights.clear();
        for (Map.Entry<EntityLiving, ItemStack[]> entry : temporary.entrySet()) {
            EntityLiving mob = entry.getKey();
            // Picking up equipment or receiving a name during this tick can
            // independently make a mob persistent. Respect those changes.
            if ((mob.hasCustomNameTag() && !alreadyNamed.contains(mob)) || (entry.getValue() != null
                    && !Arrays.equals(entry.getValue(), mob.getLastActiveItems()))) continue;
            try {
                PERSISTENT.setBoolean(mob, false);
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException(ex);
            }
        }
        temporary.clear();
        alreadyNamed.clear();
    }

    void collect(EntityPlayerMP player, PlayerManager manager, List<EntityWormhole> mouths) {
        WorldServer world = manager.getWorldServer();
        EntityTracker tracker = world.getEntityTracker();
        IntHashMap entries = ReflectionHelper.getPrivateValue(EntityTracker.class, tracker, "trackedEntityIDs", "field_72794_c");
        wanted.clear();
        observed.clear();
        exits.clear();
        for (int i = 0; i < mouths.size(); i++) {
            EntityWormhole mouth = mouths.get(i);
            double x = mouth.exitX()+0.5, y = mouth.exitY()+mouth.radius(), z = mouth.exitZ()+0.5;
            double radius = i < 2 ? 48 : 30;
            AxisAlignedBB box = AxisAlignedBB.getBoundingBox(x-radius,y-radius,z-radius,x+radius,y+radius,z+radius);
            exits.add(box);
            for (Object value : world.getEntitiesWithinAABBExcludingEntity(player,box)) {
                Entity e = (Entity) value;
                if (e.isDead) continue;
                // The server can tick an exit before the queued chunk reaches the client.
                if (e instanceof EntityLivingBase && !(e instanceof EntityPlayer))
                    observed.add(e);
                if (!manager.isPlayerWatchingChunk(player,e.chunkCoordX,e.chunkCoordZ)) continue;
                EntityTrackerEntry entry = (EntityTrackerEntry) entries.lookup(e.getEntityId());
                if (entry == null || entry.myEntity != e || local(player,entry)) continue;
                wanted.add(entry);
            }
        }
        Iterator<EntityTrackerEntry> it = remote.iterator();
        while (it.hasNext()) {
            EntityTrackerEntry entry = it.next();
            if (wanted.contains(entry)) continue;
            if (!local(player,entry)) entry.removeFromWatchingList(player);
            it.remove();
        }
        remote.addAll(wanted);
    }

    private boolean local(EntityPlayerMP player, EntityTrackerEntry entry) {
        return Math.abs(player.posX - entry.lastScaledXPosition / 32) <= entry.blocksDistanceThreshold
                && Math.abs(player.posZ - entry.lastScaledZPosition / 32) <= entry.blocksDistanceThreshold;
    }

    void sync(EntityPlayerMP player, PlayerManager manager) {
        List removals = null;
        for (EntityTrackerEntry entry : remote) {
            Entity e = entry.myEntity;
            if (e.isDead || e.worldObj != player.worldObj || e.worldObj.getEntityByID(e.getEntityId()) != e
                    || entry.trackingPlayers.contains(player) || local(player,entry)
                    || !manager.isPlayerWatchingChunk(player,e.chunkCoordX,e.chunkCoordZ)) continue;
            if (removals == null) removals = ReflectionHelper.getPrivateValue(EntityPlayerMP.class, player,
                    "destroyedItemsNetCache", "field_71130_g");
            // Vanilla may have queued a range-based despawn earlier this tick.
            if (removals.remove(Integer.valueOf(e.getEntityId()))) {
                entry.trackingPlayers.add(player);
                // A moving mob can leave vanilla tracking on the same tick
                // as a relative move. Restore the exact base of later deltas.
                if (e instanceof EntityLivingBase) {
                    player.playerNetServerHandler.sendPacket(new S18PacketEntityTeleport(e.getEntityId(),
                            entry.lastScaledXPosition, entry.lastScaledYPosition, entry.lastScaledZPosition,
                            (byte)entry.lastYaw, (byte)entry.lastPitch));
                    player.playerNetServerHandler.sendPacket(new S19PacketEntityHeadLook(e, (byte)entry.lastHeadMotion));
                }
                continue;
            }
            int range = entry.blocksDistanceThreshold;
            try {
                // Use vanilla/Forge spawn handling (equipment, profiles, mod data)
                // for this one observer only. Never change the observer's position.
                entry.blocksDistanceThreshold = 1 + (int)Math.ceil(Math.max(
                        Math.abs(player.posX - entry.lastScaledXPosition / 32),
                        Math.abs(player.posZ - entry.lastScaledZPosition / 32)));
                entry.tryStartWachingThis(player);
            } finally { entry.blocksDistanceThreshold = range; }
        }
    }

    void release(EntityPlayerMP player) {
        endTick();
        exits.clear();
        observed.clear();
        for (EntityTrackerEntry entry : remote) if (!local(player,entry)) entry.removeFromWatchingList(player);
        remote.clear();
        wanted.clear();
    }
}
