package com.example.ntmaddon.integration;

import com.example.ntmaddon.command.CommandDudFlareFail;
import com.example.ntmaddon.entity.EntityDudPayload;
import com.example.ntmaddon.registry.BlockRegistry;
import com.example.ntmaddon.registry.ItemRegistry;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.registry.GameRegistry;
import net.minecraftforge.oredict.OreDictionary;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import java.util.ArrayList;
import java.util.Iterator;
import net.minecraft.util.AxisAlignedBB;
import net.minecraftforge.event.world.ExplosionEvent;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.MathHelper;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;

/** HBM bridge for the metadata-based flare ammo, rangefinder target, and aircraft delivery. */
public final class DudDeliveryIntegration {
    private static final String TARGET_TAG = "ntmAddonDudDeliveryTarget";
    private static final String CALLED = "ntmAddonPlaneCalled";
    private static final String FAILED = "ntmAddonDudMalfunction";
    // Bits 0-1 carry the variant and bit 2 carries the shot's outcome through both HBM entities.
    private static final int DUD_DROP = 0x44554400;
    private static final int MALFUNCTION = 4;
    private static Method rayTrace, airstrike, spawn, tracking, getThrower, getConfig;
    private static Field bomberType, bombType;
    private static String detonatingCarrier;
    private static Item flareGun;
    private static Object flareMagazine;
    private static Method gunState, firstConfig, loadedConfig;
    private static Item flareAmmo;
    private static int flareMetadata;
    private static Object[] ammoTypes;

    public static boolean isStandardFlare(ItemStack stack) {
        if (ammoTypes == null || stack.getItem() != flareAmmo) return false;
        int meta = stack.getItemDamage();
        return meta >= 0 && meta < ammoTypes.length
                && ((Enum<?>) ammoTypes[meta]).name().startsWith("G26_FLARE");
    }
    private static Block crashedDudBlock;
    private static Item rangefinderItem;
    private static int rangefinderModId = -1;
    private static final List<Object> dudConfigs = new ArrayList<Object>();

    private DudDeliveryIntegration() { }

    public static void init() {
        try {
            Class<?> items = Class.forName("com.hbm.items.ModItems");
            flareAmmo = (Item) items.getField("ammo_standard").get(null);
            rangefinderItem = (Item) items.getField("rangefinder").get(null);
            Class<?> blocks = Class.forName("com.hbm.blocks.ModBlocks");
            crashedDudBlock = (Block) blocks.getField("crashed_balefire").get(null);
            Class<?> ammoEnum = Class.forName("com.hbm.items.weapon.sedna.factory.GunFactory$EnumAmmo");
            Object flareType = ammoEnum.getField("G26_FLARE").get(null);
            flareMetadata = ((Enum<?>) flareType).ordinal();
            ammoTypes = ammoEnum.getEnumConstants();

            Item dudItem = Item.getItemFromBlock(BlockRegistry.repairedDud);
            if (flareAmmo == null || dudItem == null) {
                throw new IllegalStateException("HBM flare or dud item was not registered");
            }
            Item code = (Item) items.getField("launch_code").get(null);
            Item[] components = {(Item) items.getField("parts_legendary").get(null),
                    (Item) items.getField("launch_code_piece").get(null), code, code};
            for (int dudMeta = 0; dudMeta < 4; dudMeta++) {
                // Vanilla shapeless ingredients are visible to NEI, including every Legendary Parts tier.
                GameRegistry.addShapelessRecipe(new ItemStack(ItemRegistry.dudDeliveryAmmo, 1, dudMeta),
                        new ItemStack(flareAmmo, 1, flareMetadata), new ItemStack(dudItem, 1, dudMeta),
                        new ItemStack(components[dudMeta], 1, OreDictionary.WILDCARD_VALUE));
            }
            flareGun = (Item) items.getField("gun_flaregun").get(null);
            resolveAirstrike();
            registerFlareGunAmmo();
            registerRangefinderWeaponMod(items);
            MinecraftForge.EVENT_BUS.register(new DudDeliveryIntegration());
        } catch (ClassNotFoundException absent) {
            // HBM is optional; the accessory can load without its delivery integration.
        } catch (Exception error) {
            FMLLog.warning("[NTM Addon] Could not enable dud flare delivery: %s", error.toString());
        }
    }

    /** Registers four real HBM magazine configs backed by the addon ammo item's metadata. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void registerFlareGunAmmo() throws Exception {
        Class<?> factory = Class.forName("com.hbm.items.weapon.sedna.factory.XFactory40mm");
        Object supplyConfig = factory.getField("g26_flare_supply").get(null);
        Class<?> configClass = supplyConfig.getClass();
        // HBM's reload orchestra looks up the spent shell by name. Never recolor the shared supply shell.
        Field casing = configClass.getField("casing");
        Class<?> casingClass = casing.getType();
        Object blackShell = casingClass.getMethod("clone").invoke(casing.get(supplyConfig));
        casingClass.getMethod("setColor", int[].class).invoke(blackShell, new int[] {0x24272C});
        casingClass.getMethod("register", String.class).invoke(blackShell, "ntm_addon_dud_flare");
        Method clone = configClass.getMethod("clone");
        Method setItem = configClass.getMethod("setItem", ItemStack.class);
        Method setOnUpdate = configClass.getMethod("setOnUpdate", Consumer.class);
        ItemStack gun = new ItemStack(flareGun);
        Object gunConfig = flareGun.getClass().getMethod("getConfig", ItemStack.class, int.class).invoke(flareGun, gun, 0);
        Object receivers = gunConfig.getClass().getMethod("getReceivers", ItemStack.class).invoke(gunConfig, gun);
        int receiverCount = java.lang.reflect.Array.getLength(receivers);

        for (int metadata = 0; metadata < 4; metadata++) {
            Object config = clone.invoke(supplyConfig);
            casing.set(config, blackShell);
            setItem.invoke(config, new ItemStack(ItemRegistry.dudDeliveryAmmo, 1, metadata));
            final int variant = metadata;
            // An undesignated shot follows XFactory40mm's Supply Flare timing and location.
            setOnUpdate.invoke(config, new Consumer<Entity>() {
                @Override public void accept(Entity flare) {
                    if (flare.worldObj.isRemote || flare.ticksExisted != 40 || flare.getEntityData().getBoolean(CALLED)) return;
                    try {
                        callPlane(flare, MathHelper.floor_double(flare.posX), MathHelper.floor_double(flare.posZ), variant);
                    } catch (Exception error) {
                        FMLLog.warning("[NTM Addon] Could not dispatch flare plane: %s", error);
                    }
                }
            });
            dudConfigs.add(config);
            for (int i = 0; i < receiverCount; i++) {
                Object receiver = java.lang.reflect.Array.get(receivers, i);
                Object magazine = receiver.getClass().getMethod("getMagazine", ItemStack.class)
                        .invoke(receiver, gun);
                if (magazine != null) {
                    if (i == 0) flareMagazine = magazine;
                    List accepted = (List) magazine.getClass().getField("acceptedBullets").get(magazine);
                    if (!accepted.contains(config)) accepted.add(config);
                }
            }
        }
    }

    public static boolean showsDudFlare(ItemStack gun, EntityPlayer player) throws Exception {
        if (flareMagazine == null || gun == null || gun.getItem() != flareGun) return false;
        if (gunState == null) {
            Class<?> magazine = flareMagazine.getClass();
            firstConfig = magazine.getMethod("getFirstConfig", ItemStack.class, IInventory.class);
            loadedConfig = magazine.getMethod("getType", ItemStack.class, IInventory.class);
            gunState = flareGun.getClass().getMethod("getState", ItemStack.class, int.class);
        }
        // HBM commits a single-shot reload at the end of the animation. Preview its inventory choice.
        Enum<?> state = (Enum<?>) gunState.invoke(null, gun, 0);
        Method config = "RELOADING".equals(state.name()) ? firstConfig : loadedConfig;
        return dudConfigs.contains(config.invoke(flareMagazine, gun, player.inventory));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void registerRangefinderWeaponMod(Class<?> items) throws Exception {
        Class<?> manager = Class.forName("com.hbm.items.weapon.sedna.mods.XWeaponModManager");
        Class<?> definitionClass = Class.forName(
                "com.hbm.items.weapon.sedna.mods.XWeaponModManager$WeaponModDefinition");
        Class<?> modInterface = Class.forName("com.hbm.items.weapon.sedna.mods.IWeaponMod");
        final ItemStack rangefinderStack = new ItemStack(rangefinderItem, 1, 0);
        Object mod = Proxy.newProxyInstance(modInterface.getClassLoader(), new Class[] {modInterface},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        String name = method.getName();
                        if ("getModPriority".equals(name)) return Integer.valueOf(0);
                        if ("getSlots".equals(name)) return new String[] {"rangefinder"};
                        if ("eval".equals(name)) {
                            if ("CON_ONPRESSSECONDARY".equals(args[2])) return DESIGNATE;
                            return args[0];
                        }
                        if ("onUninstall".equals(name)) {
                            ItemStack gun = (ItemStack) args[0];
                            if (gun.hasTagCompound()) gun.getTagCompound().removeTag(TARGET_TAG);
                            return null;
                        }
                        if ("hashCode".equals(name)) return Integer.valueOf(System.identityHashCode(proxy));
                        if ("equals".equals(name)) return Boolean.valueOf(args != null && args[0] == proxy);
                        if ("toString".equals(name)) return "NTM Addon Flare Gun Rangefinder Mod";
                        return null;
                    }
                });

        Constructor<?> definitionConstructor = definitionClass.getConstructor(ItemStack.class);
        Object definition = definitionConstructor.newInstance(rangefinderStack);
        Method addGunMod = definitionClass.getMethod("addMod", Item.class, modInterface);
        addGunMod.invoke(definition, items.getField("gun_flaregun").get(null), mod);

        Map idToMod = (Map) manager.getField("idToMod").get(null);
        Map modToStack = (Map) manager.getField("modToStack").get(null);
        int nextId = 0;
        for (Object key : idToMod.keySet()) {
            if (key instanceof Number) nextId = Math.max(nextId, ((Number) key).intValue() + 1);
        }
        rangefinderModId = nextId;
        idToMod.put(Integer.valueOf(rangefinderModId), mod);
        modToStack.put(mod, rangefinderStack);
    }

    // HBM invokes this only on a secondary-key press with the modification installed.
    private static final BiConsumer<ItemStack, Object> DESIGNATE = new BiConsumer<ItemStack, Object>() {
        @Override public void accept(ItemStack gun, Object context) {
            try {
                Object entity = context.getClass().getField("entity").get(context);
                if (!(entity instanceof EntityPlayer)) return;
                EntityPlayer player = (EntityPlayer) entity;
                if (player.worldObj.isRemote) return;
                MovingObjectPosition hit = (MovingObjectPosition) rayTrace.invoke(null, player, 500D, 1F);
                if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
                NBTTagCompound target = new NBTTagCompound();
                target.setInteger("x", hit.blockX);
                target.setInteger("y", hit.blockY);
                target.setInteger("z", hit.blockZ);
                target.setInteger("dimension", player.worldObj.provider.dimensionId);
                gun.setTagInfo(TARGET_TAG, target);
                player.worldObj.playSoundAtEntity(player, "hbm:item.techBleep", 1F, 1F);
                player.addChatMessage(new ChatComponentTranslation("message.ntm_addon.dud_target_set",
                        hit.blockX, hit.blockY, hit.blockZ));
            } catch (Exception error) {
                FMLLog.warning("[NTM Addon] Rangefinder targeting failed: %s", error);
            }
        }
    };

    private static void resolveAirstrike() throws Exception {
        rayTrace = Class.forName("com.hbm.lib.Library").getMethod("rayTrace", EntityPlayer.class, double.class, float.class);
        Class<?> bomber = Class.forName("com.hbm.entity.logic.EntityBomber");
        airstrike = bomber.getMethod("statFacABomb", World.class, double.class, double.class, double.class);
        bomberType = bomber.getDeclaredField("type");
        bomberType.setAccessible(true);
        bombType = Class.forName("com.hbm.entity.projectile.EntityBombletZeta").getField("type");
        spawn = Class.forName("com.hbm.world.WorldUtil").getMethod("loadAndSpawnEntityInWorld", Entity.class);
        tracking = Class.forName("com.hbm.util.TrackerUtil").getMethod("setTrackingRange", World.class, Entity.class, int.class);
        Class<?> bullet = Class.forName("com.hbm.entity.projectile.EntityBulletBaseMK4");
        getThrower = bullet.getMethod("getThrower");
        getConfig = bullet.getMethod("getBulletConfig");
    }

    @SubscribeEvent
    public void onEntityJoinWorld(EntityJoinWorldEvent event) {
        if (event.world.isRemote) return;
        Entity entity = event.entity;
        try {
            if (bombType.getDeclaringClass().isInstance(entity)) {
                // EntityBomber copies its type into the bomblet. Only replace our dud deliveries.
                int type = bombType.getInt(entity);
                if ((type & ~(3 | MALFUNCTION)) != DUD_DROP) return;
                event.setCanceled(true);
                EntityDudPayload payload = new EntityDudPayload(event.world, entity.posX, entity.posY,
                        entity.posZ, type & 3, (type & MALFUNCTION) != 0);
                // HBM releases within half a block horizontally and one block below the bomber.
                AxisAlignedBB release = AxisAlignedBB.getBoundingBox(entity.posX - 1, entity.posY - 1, entity.posZ - 1,
                        entity.posX + 1, entity.posY + 1, entity.posZ + 1);
                for (Object candidate : event.world.getEntitiesWithinAABB(bomberType.getDeclaringClass(), release)) {
                    Entity plane = (Entity) candidate;
                    if (bomberType.getInt(plane) == type && plane.motionX == entity.motionX && plane.motionZ == entity.motionZ) {
                        payload.setCarrier(plane);
                        break;
                    }
                }
                // Compensate for the longer fall with HBM's 0.99 horizontal drag.
                double speed = (1 - Math.pow(0.99, 45)) / (1 - Math.pow(0.99, 50));
                payload.motionX = entity.motionX * speed;
                payload.motionZ = entity.motionZ * speed;
                spawn.invoke(null, payload);
                return;
            }
            if (!getConfig.getDeclaringClass().isInstance(entity)) return;
            int meta = dudConfigs.indexOf(getConfig.invoke(entity));
            if (meta < 0 || entity.getEntityData().getBoolean(CALLED)) return;
            // Both the designated shot and the delayed supply-flare callback use this same roll.
            if (!entity.getEntityData().hasKey(FAILED)) {
                entity.getEntityData().setBoolean(FAILED, CommandDudFlareFail.rollMalfunction(event.world));
            }
            Object shooter = getThrower.invoke(entity);
            if (!(shooter instanceof EntityPlayer)) return;
            ItemStack gun = ((EntityPlayer) shooter).getHeldItem();
            if (gun == null || gun.getItem() != flareGun || !gun.hasTagCompound()) return;
            NBTTagCompound tag = gun.getTagCompound();
            NBTTagCompound target = tag.getCompoundTag(TARGET_TAG);
            if (!target.hasKey("dimension") || target.getInteger("dimension") != event.world.provider.dimensionId) return;
            for (int id : tag.getIntArray("KEY_MOD_LIST_0")) {
                if (id != rangefinderModId) continue;
                callPlane(entity, target.getInteger("x"), target.getInteger("z"), meta);
                tag.removeTag(TARGET_TAG);
                return;
            }
        } catch (Exception error) {
            FMLLog.warning("[NTM Addon] Could not dispatch dud delivery: %s", error);
        }
    }

    private static void callPlane(Entity flare, int x, int z, int meta) throws Exception {
        World world = flare.worldObj;
        world.getChunkFromBlockCoords(x, z);
        Entity plane = (Entity) airstrike.invoke(null, world, x + 0.5D, world.getHeightValue(x, z) + 10D, z + 0.5D);
        bomberType.setInt(plane, DUD_DROP | meta | (flare.getEntityData().getBoolean(FAILED) ? MALFUNCTION : 0));
        flare.getEntityData().setBoolean(CALLED, true);
        spawn.invoke(null, plane);
        // Use vanilla's player-relative tracking cutoff. A distant designated flight must still release its load.
        tracking.invoke(null, world, plane, MinecraftServer.getServer().getConfigurationManager().getEntityViewDistance());
    }

    // X5896 already rejects nuclearBlast on planes. Conventional VNT uses Forge's affected list.
    @SubscribeEvent
    public void onDetonate(ExplosionEvent.Detonate event) {
        if (detonatingCarrier == null || event.world.isRemote) return;
        for (Iterator<Entity> it = event.getAffectedEntities().iterator(); it.hasNext();) {
            if (detonatingCarrier.equals(it.next().getUniqueID().toString())) {
                it.remove();
                break;
            }
        }
    }

    /** Resolve the outcome chosen at firing. Placed duds never use this path. */
    public static void detonateDroppedDud(World world, int x, int y, int z, int metadata, String carrierId,
            boolean malfunction) {
        if (world.isRemote || crashedDudBlock == null) return;
        metadata &= 3;
        String previous = detonatingCarrier;
        detonatingCarrier = carrierId.isEmpty() ? null : carrierId;
        try {
            if (malfunction) {
                meteorImpact(world, x, y, z, metadata);
                return;
            }
            // Use the nearest air above the surface so HBM removes only the temporary dud.
            while (y < world.getHeight() && !world.isAirBlock(x, y, z)) y++;
            if (y >= world.getHeight() || !world.setBlock(x, y, z, crashedDudBlock, metadata, 2)) return;
            explodeTemporaryDud(world, x, y, z);
        } finally {
            detonatingCarrier = previous;
        }
    }

    private static void meteorImpact(World world, int x, int y, int z, int metadata) {
        // Match EntityMeteor's terrain impact and sound, leaving a repairable dud instead of meteor ore.
        float strength = 5.0F + world.rand.nextFloat();
        net.minecraft.world.Explosion impact;
        try {
            // Use the charge's terrain and entity damage path, without its NOHURT attribute.
            impact = (net.minecraft.world.Explosion) Class.forName("com.hbm.explosion.ExplosionNT")
                    .getConstructor(World.class, Entity.class, double.class, double.class, double.class, float.class)
                    .newInstance(world, null, x + 0.5D, y + 1.0D, z + 0.5D, strength);
        } catch (ReflectiveOperationException absent) {
            impact = null;
        }
        if (impact == null) {
            world.createExplosion(null, x + 0.5D, y + 1.0D, z + 0.5D, strength, true);
        } else {
            impact.isSmoking = true;
            if (net.minecraftforge.event.ForgeEventFactory.onExplosionStart(world, impact)) return;
            impact.doExplosionA();
            impact.doExplosionB(false);
        }
        impactEffects(world,x+.5,y+1,z+.5);

        // Prefer the center. If it opened into a cave, try the adjacent crater floor first.
        if (placeDamagedDud(world, x, y, z, metadata, 8)) return;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if ((dx != 0 || dz != 0) && placeDamagedDud(world, x + dx, y, z + dz, metadata, 8)) return;
            }
        }
        placeDamagedDud(world, x, y, z, metadata, y);
    }

    static void impactEffects(World world,double x,double y,double z) {
        // Same one-shot smoke cloud as HBM's DetMiner.explode.
        try {
            Class.forName("com.hbm.explosion.ExplosionLarge")
                    .getMethod("spawnParticles", World.class, double.class, double.class, double.class, int.class)
                    .invoke(null, world, x,y,z, 30);
        } catch (Exception error) {
            FMLLog.warning("[NTM Addon] Could not display impact smoke: %s", error);
        }
        world.playSoundEffect(x,y,z, "hbm:entity.oldExplosion",
                10000.0F, 0.5F + world.rand.nextFloat() * 0.1F);

    }

    private static boolean placeDamagedDud(World world, int x, int y, int z, int metadata, int depth) {
        int bottom = Math.max(0, y - depth);
        while (y >= bottom && world.isAirBlock(x, y, z)) y--;
        if (y < bottom || y + 1 >= world.getHeight() || !world.isAirBlock(x, y + 1, z)) return false;
        if (!world.setBlock(x, y + 1, z, crashedDudBlock, metadata, 3)) return false;
        DudRepairState.clear(world, x, y + 1, z);
        return true;
    }

    private static void explodeTemporaryDud(World world, int x, int y, int z) {
        try {
            crashedDudBlock.getClass().getMethod("explode", World.class, int.class, int.class, int.class)
                    .invoke(crashedDudBlock, world, x, y, z);
        } catch (Exception error) {
            FMLLog.warning("[NTM Addon] Could not detonate dropped dud payload: %s", error.toString());
            if (world.getBlock(x, y, z) == crashedDudBlock) world.setBlockToAir(x, y, z);
        }
    }
}
