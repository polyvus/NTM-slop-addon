package com.example.ntmaddon.entity;

import com.example.ntmaddon.command.CommandDudFlareFail;
import com.example.ntmaddon.integration.DudDeliveryIntegration;
import cpw.mods.fml.common.registry.IEntityAdditionalSpawnData;
import io.netty.buffer.ByteBuf;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/** Uses the airstrike bomblet trajectory with the repaired dud's metadata and impact effect. */
public class EntityDudPayload extends Entity implements IEntityAdditionalSpawnData {
    private String carrierId = "";
    private boolean malfunction;

    public void setCarrier(Entity carrier) {
        carrierId = carrier.getUniqueID().toString();
    }

    private static final int WATCH_DUD_META = 20;

    public EntityDudPayload(World world) {
        super(world);
        setSize(0.98F, 0.98F);
        noClip = true;
        ignoreFrustumCheck = true;
        renderDistanceWeight = 4D;
        dataWatcher.addObject(WATCH_DUD_META, Integer.valueOf(0));
    }

    public EntityDudPayload(World world, double x, double y, double z, int metadata) {
        // Legacy addon planes have no outcome stored on their flare.
        this(world, x, y, z, metadata, !world.isRemote && CommandDudFlareFail.rollMalfunction(world));
    }

    public EntityDudPayload(World world, double x, double y, double z, int metadata, boolean malfunction) {
        this(world);
        this.malfunction = malfunction;
        setPosition(x, y, z);
        dataWatcher.updateObject(WATCH_DUD_META, Integer.valueOf(metadata & 3));
    }

    public int getDudMetadata() {
        return dataWatcher.getWatchableObjectInt(WATCH_DUD_META) & 3;
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (isDead) return;
        prevPosX = lastTickPosX = posX;
        prevPosY = lastTickPosY = posY;
        prevPosZ = lastTickPosZ = posZ;
        setPosition(posX + motionX, posY + motionY, posZ + motionZ);
        motionX *= 0.99D;
        motionZ *= 0.99D;
        motionY -= 0.05D;

        // EntityBombletZeta.rotation, expressed for the dud models' +Z nose axis.
        prevRotationYaw = rotationYaw;
        prevRotationPitch = rotationPitch;
        rotationYaw = (float) Math.toDegrees(Math.atan2(motionX, motionZ));
        rotationPitch = (float) Math.toDegrees(Math.atan2(-motionY, Math.hypot(motionX, motionZ)));
        prevRotationYaw = rotationYaw - MathHelper.wrapAngleTo180_float(rotationYaw - prevRotationYaw);

        if (worldObj.isRemote) return;
        MovingObjectPosition hit = worldObj.rayTraceBlocks(Vec3.createVectorHelper(prevPosX, prevPosY, prevPosZ),
                Vec3.createVectorHelper(posX, posY, posZ), true);
        if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            setDead();
            DudDeliveryIntegration.detonateDroppedDud(worldObj, hit.blockX, hit.blockY, hit.blockZ,
                    getDudMetadata(), carrierId, malfunction);
        } else if (posY < 0) {
            setDead();
        }
    }

    @Override protected void entityInit() { }

    @Override
    protected void readEntityFromNBT(NBTTagCompound tag) {
        carrierId = tag.getString("carrierId");
        malfunction = tag.getBoolean("malfunction");
        dataWatcher.updateObject(WATCH_DUD_META, Integer.valueOf(tag.getInteger("dudMeta") & 3));
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound tag) {
        tag.setString("carrierId", carrierId);
        tag.setBoolean("malfunction", malfunction);
        tag.setInteger("dudMeta", getDudMetadata());
    }

    @Override public void writeSpawnData(ByteBuf buffer) { buffer.writeByte(getDudMetadata()); }
    @Override public void readSpawnData(ByteBuf buffer) {
        dataWatcher.updateObject(WATCH_DUD_META, Integer.valueOf(buffer.readByte() & 3));
    }
}
