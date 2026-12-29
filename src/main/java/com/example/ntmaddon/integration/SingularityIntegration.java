package com.example.ntmaddon.integration;

import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;

public final class SingularityIntegration {
    private static final String DROP_TAG = "ntmAddonSingularityDrop";
    // X5896 uses 16 for radius. The extra byte travels in the normal spawn metadata.
    private static final int DROP_WATCHER = 17;
    public static Class<? extends Entity> blackHole, vortex, ragingVortex;
    private static Class<?> singularity;

    private SingularityIntegration() { }

    public static void init() {
        if (!Loader.isModLoaded("hbm")) return;
        try {
            singularity = Class.forName("com.hbm.items.special.ItemSingularity");
            vortex = Class.forName("com.hbm.entity.effect.EntityVortex").asSubclass(Entity.class);
            ragingVortex = Class.forName("com.hbm.entity.effect.EntityRagingVortex").asSubclass(Entity.class);
            blackHole = Class.forName("com.hbm.entity.effect.EntityBlackHole").asSubclass(Entity.class);
            MinecraftForge.EVENT_BUS.register(new SingularityIntegration());
        } catch (ClassNotFoundException ex) {
            FMLLog.warning("[NTM Addon] HBM singularities unavailable: %s", ex);
        }
    }

    private static boolean isDropType(Entity entity) {
        Class<?> type = entity.getClass();
        return type == blackHole || type == vortex || type == ragingVortex;
    }

    @SubscribeEvent
    public void construct(EntityEvent.EntityConstructing event) {
        if (isDropType(event.entity)) event.entity.getDataWatcher().addObject(DROP_WATCHER, (byte) 0);
    }

    @SubscribeEvent
    public void onSpawn(EntityJoinWorldEvent event) {
        Entity hole = event.entity;
        if (event.world.isRemote || !isDropType(hole)) return;
        // ItemSingularity spawns the effect at its exact position before killing the item.
        // Forge persists entity data, so reloading the chunk doesn't require the original item.
        if (!hole.getEntityData().getBoolean(DROP_TAG)) {
            for (Object candidate : event.world.getEntitiesWithinAABB(EntityItem.class, hole.boundingBox)) {
                EntityItem item = (EntityItem) candidate;
                if (!item.isDead && item.onGround && item.posX == hole.posX && item.posY == hole.posY
                        && item.posZ == hole.posZ && singularity.isInstance(item.getEntityItem().getItem())) {
                    hole.getEntityData().setBoolean(DROP_TAG, true);
                    break;
                }
            }
        }
        if (hole.getEntityData().getBoolean(DROP_TAG)) hole.getDataWatcher().updateObject(DROP_WATCHER, (byte) 1);
    }

    public static boolean isDropped(Entity entity) {
        return isDropType(entity) && entity.getDataWatcher().getWatchableObjectByte(DROP_WATCHER) == 1;
    }

    /** Collapsed stars use the same persistent renderer marker as dropped singularities. */
    public static boolean collapse(World world, double x, double y, double z)
            throws ReflectiveOperationException {
        if (blackHole == null || world.isRemote) return false;
        Entity hole = blackHole.getConstructor(World.class, float.class).newInstance(world, 1.5F);
        hole.setPosition(x, y, z);
        hole.getEntityData().setBoolean(DROP_TAG, true);
        return world.spawnEntityInWorld(hole);
    }
}
