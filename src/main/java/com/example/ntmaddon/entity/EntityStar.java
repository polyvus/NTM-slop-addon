package com.example.ntmaddon.entity;

import com.example.ntmaddon.client.StarEffects;
import com.example.ntmaddon.item.ItemStarDetonator;
import com.example.ntmaddon.registry.ItemRegistry;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.registry.IEntityAdditionalSpawnData;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import java.lang.reflect.Method;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings.GameType;

/** A stationary star. Only the transition to a supernova needs a metadata update. */
public final class EntityStar extends Entity implements IEntityAdditionalSpawnData {
    public static final int PULSE_TICKS = 4;
    public static final int NOVA_TICKS = 48;
    private static final byte NOVA_FLASH = 40;
    private static final int NOVA_START = 16, NOVA_RADIUS = 17;
    private static final DamageSource STELLAR_HEAT = new DamageSource("ntm_addon.star")
            .setDamageBypassesArmor().setDamageIsAbsolute();
    private static Method cremate;
    private static boolean effectUnavailable;
    private StarType type;
    @SideOnly(Side.CLIENT) private net.minecraft.client.audio.ISound pulsar;

    public EntityStar(World world) {
        super(world);
        noClip = true;
        isImmuneToFire = true;
        setType(StarType.RED_DWARF);
    }

    public EntityStar(World world, StarType type, double x, double bottom, double z) {
        this(world);
        setType(type);
        setPosition(x, bottom, z);
    }

    public StarType getType() { return type; }

    private void setType(StarType type) {
        this.type = type;
        ignoreFrustumCheck = type == StarType.NEUTRON_STAR || isSupernova();
        // Keep the normal feet-based position. Forge applies yOffset before reading spawn data.
        setSize(type.diameter, type.diameter);
        setPosition(posX, posY, posZ);
    }

    @Override protected void entityInit() {
        dataWatcher.addObject(NOVA_START, 0);
        dataWatcher.addObject(NOVA_RADIUS, 0);
    }

    public double centerY() { return posY + type.radius(); }

    public int rotationTick() {
        // Two opposed beams, one pulse per half-turn. No per-pulse packets.
        return (int) ((worldObj.getTotalWorldTime() + getEntityId() * 7L) % (2 * PULSE_TICKS));
    }

    public boolean isSupernova() { return novaRadius() > 0; }
    public int novaRadius() { return dataWatcher.getWatchableObjectInt(NOVA_RADIUS); }
    public int novaAge() { return (int) worldObj.getTotalWorldTime() - dataWatcher.getWatchableObjectInt(NOVA_START); }

    public void beginSupernova(int radius) {
        dataWatcher.updateObject(NOVA_START, (int) worldObj.getTotalWorldTime());
        dataWatcher.updateObject(NOVA_RADIUS, radius);
        ignoreFrustumCheck = true;
        // A one-shot event avoids replaying the flash when a client starts tracking an old blast.
        worldObj.setEntityState(this, NOVA_FLASH);
    }

    @Override @SideOnly(Side.CLIENT)
    public void handleHealthUpdate(byte state) {
        if (state == NOVA_FLASH) StarEffects.flash();
        else super.handleHealthUpdate(state);
    }

    @SideOnly(Side.CLIENT)
    private void updatePulsar() {
        pulsar = StarEffects.updatePulsar(this, pulsar);
    }

    @Override public void onUpdate() {
        if (isDead) return;
        if (isSupernova()) {
            ignoreFrustumCheck = true;
            if (!worldObj.isRemote && novaAge() >= NOVA_TICKS) setDead();
            return;
        }
        if (worldObj.isRemote) {
            if (type == StarType.NEUTRON_STAR && rotationTick() % PULSE_TICKS == 0) {
                updatePulsar();
            }
            return;
        }
        // Check the world's players directly, without scanning blocks or allocating an entity list.
        double centerY = centerY();
        for (int i = worldObj.playerEntities.size() - 1; i >= 0; --i) {
            Object candidate = worldObj.playerEntities.get(i);
            if (!(candidate instanceof EntityPlayerMP)) continue;
            EntityPlayerMP player = (EntityPlayerMP) candidate;
            double distanceSq = player.getDistanceSq(posX, centerY - player.height * 0.5D, posZ);
            if (distanceSq > 100.0 || !player.isEntityAlive()
                    || player.theItemInWorldManager.getGameType() != GameType.SURVIVAL) continue;

            if (distanceSq <= 9.0) {
                player.attackEntityFrom(STELLAR_HEAT, Float.MAX_VALUE);
                if (!player.isEntityAlive()) burnToBones(player);
            } else if (!player.isBurning() || ticksExisted % 20 == 0) {
                player.setFire(2);
            }
        }
    }

    // HBM's dark skeleton variant of the laser rifle's ashes and disintegration effect.
    private static void burnToBones(EntityPlayerMP player) {
        if (effectUnavailable) return;
        try {
            if (cremate == null) {
                cremate = Class.forName("com.hbm.items.weapon.sedna.factory.ConfettiUtil")
                        .getMethod("cremate", EntityLivingBase.class);
            }
            cremate.invoke(null, player);
        } catch (ReflectiveOperationException ex) {
            effectUnavailable = true;
            FMLLog.warning("[NTM Addon] HBM cremation effect unavailable: %s", ex);
        }
    }
    @Override public boolean canBeCollidedWith() { return !isDead && !isSupernova(); }
    @Override public boolean interactFirst(EntityPlayer player) {
        if (!canBeCollidedWith()) return false;
        ItemStack held = player.getHeldItem();
        if (held != null && held.getItem() instanceof ItemStarDetonator) {
            held.getItem().onItemRightClick(held, worldObj, player);
            return true;
        }
        if (!player.isSneaking() || held != null) return false;
        if (!worldObj.isRemote) {
            if (!player.capabilities.isCreativeMode) {
                player.inventory.setInventorySlotContents(player.inventory.currentItem,
                        new ItemStack(ItemRegistry.star, 1, type.ordinal()));
            }
            setDead();
        }
        return true;
    }

    @Override protected void writeEntityToNBT(NBTTagCompound tag) {
        tag.setByte("StarType", (byte) type.ordinal());
        if (isSupernova()) tag.setBoolean("Detonated", true);
    }
    @Override protected void readEntityFromNBT(NBTTagCompound tag) {
        setType(StarType.fromId(tag.getByte("StarType")));
        if (tag.getBoolean("Detonated")) setDead();
    }
    @Override public void writeSpawnData(ByteBuf data) { data.writeByte(type.ordinal()); }
    @Override public void readSpawnData(ByteBuf data) { setType(StarType.fromId(data.readByte())); }
}
