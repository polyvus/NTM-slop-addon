package com.example.ntmaddon.entity;

import com.example.ntmaddon.integration.DudDeliveryIntegration;
import cpw.mods.fml.common.registry.IEntityAdditionalSpawnData;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

/** Small flyby aircraft that releases a repaired HBM dud over its designated point. */
public class EntityDudDeliveryPlane extends Entity implements IEntityAdditionalSpawnData {
    private static final int WATCH_BOMBER_STYLE = 16;
    private static final int WATCH_TARGET_X = 20;
    private static final int WATCH_TARGET_Y = 21;
    private static final int WATCH_TARGET_Z = 22;
    private static final int WATCH_DUD_META = 23;
    private static final int FLYBY_TICKS = 120;
    private int flightTicks;
    private boolean released;
    private int bomberStyle = 5;

    public EntityDudDeliveryPlane(World world) {
        super(world);
        setSize(1.0F, 1.0F);
        noClip = true;
        ignoreFrustumCheck = true;
    }

    public EntityDudDeliveryPlane(World world, int targetX, int targetY, int targetZ, int dudMetadata) {
        this(world);
        bomberStyle = world.rand.nextInt(3) + 5;
        if (world.rand.nextInt(100) == 0) bomberStyle = 8;
        dataWatcher.updateObject(WATCH_BOMBER_STYLE, Byte.valueOf((byte) bomberStyle));
        dataWatcher.updateObject(WATCH_TARGET_X, Integer.valueOf(targetX));
        dataWatcher.updateObject(WATCH_TARGET_Y, Integer.valueOf(targetY));
        dataWatcher.updateObject(WATCH_TARGET_Z, Integer.valueOf(targetZ));
        dataWatcher.updateObject(WATCH_DUD_META, Integer.valueOf(dudMetadata));
        setPosition(targetX - 64, targetY + 36, targetZ + 0.5D);
    }

    @Override
    protected void entityInit() {
        dataWatcher.addObject(WATCH_BOMBER_STYLE, Byte.valueOf((byte) 5));
        dataWatcher.addObject(WATCH_TARGET_X, Integer.valueOf(0));
        dataWatcher.addObject(WATCH_TARGET_Y, Integer.valueOf(0));
        dataWatcher.addObject(WATCH_TARGET_Z, Integer.valueOf(0));
        dataWatcher.addObject(WATCH_DUD_META, Integer.valueOf(0));
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        flightTicks++;
        int targetX = dataWatcher.getWatchableObjectInt(WATCH_TARGET_X);
        int targetY = dataWatcher.getWatchableObjectInt(WATCH_TARGET_Y);
        int targetZ = dataWatcher.getWatchableObjectInt(WATCH_TARGET_Z);
        prevRotationYaw = rotationYaw;
        setPosition(targetX - 64.0D + (128.0D * flightTicks / FLYBY_TICKS),
                targetY + 36.0D, targetZ + 0.5D);
        rotationYaw = 90.0F;

        if (!worldObj.isRemote && !released && flightTicks >= FLYBY_TICKS / 2) {
            released = true;
            worldObj.spawnEntityInWorld(new EntityDudPayload(worldObj, posX, posY - 2.0D, posZ,
                    dataWatcher.getWatchableObjectInt(WATCH_DUD_META)));
        }
        if (flightTicks > FLYBY_TICKS) setDead();
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound tag) {
        flightTicks = tag.getInteger("flightTicks");
        released = tag.getBoolean("released");
        bomberStyle = tag.getInteger("bomberStyle");
        if (bomberStyle < 5 || bomberStyle > 8) bomberStyle = 5;
        dataWatcher.updateObject(WATCH_BOMBER_STYLE, Byte.valueOf((byte) bomberStyle));
        dataWatcher.updateObject(WATCH_TARGET_X, Integer.valueOf(tag.getInteger("targetX")));
        dataWatcher.updateObject(WATCH_TARGET_Y, Integer.valueOf(tag.getInteger("targetY")));
        dataWatcher.updateObject(WATCH_TARGET_Z, Integer.valueOf(tag.getInteger("targetZ")));
        dataWatcher.updateObject(WATCH_DUD_META, Integer.valueOf(tag.getInteger("dudMeta")));
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound tag) {
        tag.setInteger("flightTicks", flightTicks);
        tag.setBoolean("released", released);
        tag.setInteger("bomberStyle", dataWatcher.getWatchableObjectByte(WATCH_BOMBER_STYLE));
        tag.setInteger("targetX", dataWatcher.getWatchableObjectInt(WATCH_TARGET_X));
        tag.setInteger("targetY", dataWatcher.getWatchableObjectInt(WATCH_TARGET_Y));
        tag.setInteger("targetZ", dataWatcher.getWatchableObjectInt(WATCH_TARGET_Z));
        tag.setInteger("dudMeta", dataWatcher.getWatchableObjectInt(WATCH_DUD_META));
    }

    @Override
    public void writeSpawnData(ByteBuf buffer) {
        buffer.writeInt(dataWatcher.getWatchableObjectInt(WATCH_TARGET_X));
        buffer.writeInt(dataWatcher.getWatchableObjectInt(WATCH_TARGET_Y));
        buffer.writeInt(dataWatcher.getWatchableObjectInt(WATCH_TARGET_Z));
        buffer.writeInt(dataWatcher.getWatchableObjectInt(WATCH_DUD_META));
        buffer.writeInt(flightTicks);
        buffer.writeByte(dataWatcher.getWatchableObjectByte(WATCH_BOMBER_STYLE));
    }

    @Override
    public void readSpawnData(ByteBuf buffer) {
        dataWatcher.updateObject(WATCH_TARGET_X, Integer.valueOf(buffer.readInt()));
        dataWatcher.updateObject(WATCH_TARGET_Y, Integer.valueOf(buffer.readInt()));
        dataWatcher.updateObject(WATCH_TARGET_Z, Integer.valueOf(buffer.readInt()));
        dataWatcher.updateObject(WATCH_DUD_META, Integer.valueOf(buffer.readInt()));
        flightTicks = buffer.readInt();
        bomberStyle = buffer.readByte();
        dataWatcher.updateObject(WATCH_BOMBER_STYLE, Byte.valueOf((byte) bomberStyle));
    }
}
