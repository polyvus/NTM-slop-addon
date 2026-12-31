package com.example.ntmaddon.entity;

import com.example.ntmaddon.item.ItemWormholeWand;
import cpw.mods.fml.common.registry.IEntityAdditionalSpawnData;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

public final class EntityWormhole extends Entity implements IEntityAdditionalSpawnData {
    public static final float RADIUS = 1.5F;
    public static final int VIEW_RANGE = 10;
    private static final int WIDTH = VIEW_RANGE * 2 + 1;
    private static final int BYTES = WIDTH * WIDTH * WIDTH * 2;
    private static final int SIZE_WATCHER = 20;
    private float radius = RADIUS;
    public float radius() { return radius; }
    private void resize(float r) {
        int steps = ItemWormholeWand.steps(r);
        radius = steps * 0.5F;
        // setSize shifts an already spawned entity when its width increases.
        double x = posX, y = posY, z = posZ;
        setSize(steps, steps);
        setPosition(x, y, z);
        dataWatcher.updateObject(SIZE_WATCHER, (byte) steps);
    }
    private int exitX, exitY, exitZ;
    private PortalTurn turn = PortalTurn.ALIGNED;
    public PortalTurn turn() { return turn; }
    private UUID partner;
    private byte[] view;
    // Null marks initial occupants or a blocked crossing. Others store the direction back to the entry side.
    private final Map<Entity, Vec3> arrived = new HashMap<Entity, Vec3>();

    public EntityWormhole(World world) {
        super(world);
        setSize(RADIUS * 2, RADIUS * 2);
        noClip = true;
        isImmuneToFire = true;
    }

    private EntityWormhole(World world, int x, int y, int z) {
        this(world);
        anchor(x, y, z);
    }

    // Fixed endpoints must not interpolate from the origin or follow the
    // sub-block offset of a vanilla entity teleport packet after re-tracking.
    private void anchor(int x, int y, int z) {
        setPosition(x + 0.5, y, z + 0.5);
        prevPosX = lastTickPosX = posX;
        prevPosY = lastTickPosY = posY;
        prevPosZ = lastTickPosZ = posZ;
    }

    @Override public void setPositionAndRotation2(double x, double y, double z, float yaw, float pitch, int ticks) {
        anchor(MathHelper.floor_double(x), (int)Math.round(y), MathHelper.floor_double(z));
    }

    @Override protected void entityInit() {
        dataWatcher.addObject(SIZE_WATCHER, (byte) ItemWormholeWand.MIN_STEPS);
    }
    public double centerY() { return posY + radius; }
    public int exitX() { return exitX; }
    public int exitY() { return exitY; }
    public int exitZ() { return exitZ; }
    public byte[] view() { return view; }

    public static boolean clearSite(World world, int x, int y, int z) {
        if (x < -29999990 || x >= 29999990 || z < -29999990 || z >= 29999990 || y < 1 || y + 2 >= world.getHeight()) return false;
        if (!World.doesBlockHaveSolidTopSurface(world, x, y - 1, z)) return false;
        for (int h = 0; h < 3; h++) {
            Block block = world.getBlock(x, y + h, z);
            if (block.getMaterial().blocksMovement() || block.getMaterial().isLiquid() || block.getMaterial() == Material.fire) return false;
        }
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(x - 1, y, z - 1, x + 2, y + 3, z + 2);
        return world.getEntitiesWithinAABB(EntityWormhole.class, box).isEmpty();
    }

    private static boolean allowed(EntityPlayer player, ItemStack wand, World world, int x, int y, int z) {
        return clearSite(world, x, y, z) && world.canMineBlock(player, x, y - 1, z)
                && player.canPlayerEdit(x, y - 1, z, 1, wand);
    }

    public static boolean link(EntityPlayer player, ItemStack wand, World world,
                               int ax, int ay, int az, int bx, int by, int bz, int quarters) {
        if (world.isRemote || !allowed(player, wand, world, ax, ay, az) || !allowed(player, wand, world, bx, by, bz)) return false;
        float r = ItemWormholeWand.radius(wand);
        EntityWormhole a = new EntityWormhole(world, ax, ay, az);
        EntityWormhole b = new EntityWormhole(world, bx, by, bz);
        if (!a.fits(r) || !b.fits(r)) return false;
        a.turn = PortalTurn.of(quarters);
        b.turn = PortalTurn.of(-quarters);
        a.resize(r);
        b.resize(a.radius);
        a.connect(b, bx, by, bz);
        b.connect(a, ax, ay, az);
        if (!world.spawnEntityInWorld(a)) return false;
        if (!world.spawnEntityInWorld(b)) {
            a.setDead();
            return false;
        }
        world.playSoundAtEntity(player, "portal.trigger", 0.45F, 1.35F);
        return true;
    }

    public boolean adjust(EntityPlayer player, ItemStack wand, int delta) {
        int steps = MathHelper.clamp_int(ItemWormholeWand.steps(radius) + delta,
                ItemWormholeWand.MIN_STEPS, ItemWormholeWand.MAX_STEPS);
        float next = steps * 0.5F;
        EntityWormhole other = partner();
        if (other == null || !editable(player, wand) || !other.editable(player, wand)) return false;
        if (next > radius && (getDistanceSqToEntity(other) < (steps + 1) * (steps + 1)
                || !fits(next) || !other.fits(next))) return false;
        if (next != radius) {
            applyRadius(next);
            other.applyRadius(next);
        }
        ItemWormholeWand.setRadius(wand, player, steps);
        return true;
    }

    private boolean editable(EntityPlayer player, ItemStack wand) {
        int x = MathHelper.floor_double(posX), y = (int) posY - 1, z = MathHelper.floor_double(posZ);
        return worldObj.canMineBlock(player, x, y, z) && player.canPlayerEdit(x, y, z, 1, wand);
    }

    private boolean fits(float next) {
        if (posY + next * 2 > worldObj.getHeight()) return false;
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(posX-next, posY, posZ-next, posX+next, posY+2*next, posZ+next);
        for (Object value : worldObj.getEntitiesWithinAABB(EntityWormhole.class, box.expand(10, 10, 10))) {
            EntityWormhole portal = (EntityWormhole) value;
            if (portal == this || portal.isDead || portal.getUniqueID().equals(partner)) continue;
            double sum = next + portal.radius;
            if (portal.getDistanceSq(posX, posY + next - portal.radius, posZ) < sum * sum) return false;
        }
        return true;
    }

    private void applyRadius(float next) {
        resize(next);
        arrived.clear();
        for (Object value : worldObj.getEntitiesWithinAABBExcludingEntity(this, boundingBox)) {
            Entity e = (Entity) value;
            if (traveler(e) && inside(e)) arrived.put(e, null);
        }
    }

    private void connect(EntityWormhole other, int x, int y, int z) {
        partner = other.getUniqueID();
        exitX = x;
        exitY = y;
        exitZ = z;
        view = snapshot(worldObj, x, y + 1, z, VIEW_RANGE);
    }

    // A compact block preview for exits outside the client's loaded chunks.
    // Only IDs and metadata are needed. Never load extra chunks for a preview.
    public static byte[] snapshot(World world, int x, int y, int z, int range) {
        int size = 2 * range + 1;
        byte[] data = new byte[size * size * size * 2];
        for (int dz = -range; dz <= range; dz++) for (int dx = -range; dx <= range; dx++) {
            if (!world.blockExists(x + dx, y, z + dz)) continue;
            int index = ((dz + range) * size + dx + range) * size * 2;
            for (int dy = -range; dy <= range; dy++, index += 2) {
                Block block = world.getBlock(x + dx, y + dy, z + dz);
                Material m = block.getMaterial();
                if (m == Material.air || (!m.blocksMovement() && !m.isLiquid())) continue;
                int id = Block.getIdFromBlock(block);
                data[index] = (byte) (id >> 4);
                data[index + 1] = (byte) ((id << 4) | world.getBlockMetadata(x + dx, y + dy, z + dz));
            }
        }
        return data;
    }

    // Resolve the exact partner for travel and wand actions. Idle mouths hold no chunk tickets.
    private EntityWormhole partner() {
        worldObj.getChunkFromBlockCoords(exitX, exitZ);
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(exitX, exitY, exitZ, exitX + 1, exitY + 2, exitZ + 1);
        for (Object candidate : worldObj.getEntitiesWithinAABB(EntityWormhole.class, box)) {
            EntityWormhole other = (EntityWormhole) candidate;
            if (!other.isDead && other.getUniqueID().equals(partner) && getUniqueID().equals(other.partner)) return other;
        }
        return null;
    }

    @Override public boolean canBeCollidedWith() { return !isDead; }

    @Override public boolean interactFirst(EntityPlayer player) {
        ItemStack held = player.getHeldItem();
        if (held == null || !(held.getItem() instanceof ItemWormholeWand) || !player.isSneaking()) return false;
        if (worldObj.isRemote || ItemWormholeWand.open(held, player, worldObj)) return true;
        if (ticksExisted < 12 || !editable(player, held)) return true;
        EntityWormhole other = partner();
        if (other != null) other.setDead();
        setDead();
        ItemWormholeWand.tell(player, "closed");
        return true;
    }

    private static boolean traveler(Entity e) {
        return (e instanceof EntityLivingBase || e instanceof EntityItem) && !e.isDead
                && e.ridingEntity == null && e.riddenByEntity == null;
    }

    private static double heightAt(Entity e) {
        return e instanceof EntityPlayer ? e.boundingBox.minY + e.getEyeHeight() : (e.boundingBox.minY + e.boundingBox.maxY) * 0.5;
    }

    private boolean inside(Entity e) {
        return getDistanceSq(e.posX, heightAt(e) - radius, e.posZ) < radius * radius;
    }

    @Override public void onUpdate() {
        if (isDead) return;
        if (worldObj.isRemote) {
            int steps = dataWatcher.getWatchableObjectByte(SIZE_WATCHER);
            if (steps != width) resize(steps * 0.5F);
            return;
        }
        // Re-arm at the spherical boundary, independent of the player's gaze or hitbox.
        Iterator<Map.Entry<Entity, Vec3>> it = arrived.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Entity, Vec3> arrival = it.next();
            Entity e = arrival.getKey();
            if (!traveler(e) || worldObj.getEntityByID(e.getEntityId()) != e) {
                it.remove();
                continue;
            }
            if (inside(e)) continue;
            Vec3 entry = arrival.getValue();
            it.remove();
            if (entry == null || !(e instanceof EntityPlayer)) continue;
            double dx = e.posX - posX, dy = heightAt(e) - centerY(), dz = e.posZ - posZ;
            // Leaving through the side we entered reverses the crossing. Walking
            // through the opposite side continues into the destination world.
            double side = dx * entry.xCoord + dz * entry.zCoord + dy * entry.yCoord;
            if (side > 0 && dx*dx + dy*dy + dz*dz <= (radius+1.5)*(radius+1.5)) {
                EntityWormhole other = partner();
                if (other == null || !travel(e, other)) ItemWormholeWand.tell((EntityPlayer) e, "obstructed");
            }
        }
        List nearby = worldObj.getEntitiesWithinAABBExcludingEntity(this, boundingBox);
        for (Object object : nearby) {
            Entity e = (Entity) object;
            if (!traveler(e) || arrived.containsKey(e) || !inside(e)) continue;
            if (ticksExisted == 1) {
                arrived.put(e, null);
                continue;
            }
            EntityWormhole other = partner();
            if (other == null || !travel(e, other)) {
                if (e instanceof EntityPlayer) ItemWormholeWand.tell((EntityPlayer) e, "obstructed");
                arrived.put(e, null);
            }
        }
    }

    private boolean travel(Entity e, EntityWormhole other) {
        double ox = e.posX - posX, oz = e.posZ - posZ;
        double x = other.posX + turn.x(ox, oz), z = other.posZ + turn.z(ox, oz);
        // Vanilla resets ySize on a player correction. Anchor the transform at
        // the feet so a temporary step offset never becomes permanent height.
        double feet = e.boundingBox.minY;
        double y = other.posY + (feet - posY) + e.yOffset;
        if (e.onGround && !World.doesBlockHaveSolidTopSurface(worldObj, MathHelper.floor_double(x),
                MathHelper.floor_double(e.boundingBox.minY + other.posY - posY) - 1, MathHelper.floor_double(z))) return false;
        AxisAlignedBB box = e.boundingBox.getOffsetBoundingBox(x - e.posX, other.posY - posY, z - e.posZ);
        if (!worldObj.getCollidingBoundingBoxes(e, box).isEmpty() || worldObj.isAnyLiquid(box)
                || worldObj.isMaterialInBB(box, Material.fire)) return false;
        double sx = e.posX - e.prevPosX, sz = e.posZ - e.prevPosZ;
        double vx = turn.x(sx,sz), vy = e.posY - e.prevPosY, vz = turn.z(sx,sz);
        double mx = turn.x(e.motionX,e.motionZ), my = e.motionY, mz = turn.z(e.motionX,e.motionZ);
        e.rotationYaw += turn.degrees;
        e.prevRotationYaw += turn.degrees;
        if (e instanceof EntityLivingBase) {
            EntityLivingBase living = (EntityLivingBase) e;
            living.rotationYawHead += turn.degrees;
            living.prevRotationYawHead += turn.degrees;
            living.renderYawOffset += turn.degrees;
            living.prevRenderYawOffset += turn.degrees;
        }
        e.ySize = 0;
        if (e instanceof EntityLivingBase) ((EntityLivingBase) e).setPositionAndUpdate(x, y, z);
        else e.setPosition(x, y, z);
        e.motionX = mx;
        e.motionY = my;
        e.motionZ = mz;
        if (!(e instanceof EntityPlayer)) e.velocityChanged = true;
        if (e instanceof EntityLivingBase) WormholeChunks.crossed(this, e);
        if (other.inside(e)) {
            double dx = x - other.posX, dy = heightAt(e) - other.centerY(), dz = z - other.posZ;
            // A glancing path may leave on the same hemisphere. Prefer the actual
            // incoming direction whenever the previous position is available.
            double speedSq = vx*vx + vy*vy + vz*vz;
            boolean inward = speedSq > 0.0001 && speedSq < 4 && dx*vx + dy*vy + dz*vz < 0;
            if (inward) {
                other.arrived.put(e, Vec3.createVectorHelper(-vx, -vy, -vz));
            } else {
                // A ground-level crossing of a large sphere sits well below its center.
                other.arrived.put(e, Vec3.createVectorHelper(dx, dx*dx + dz*dz < 0.01 ? dy : 0, dz));
            }
        }
        if (e instanceof net.minecraft.entity.player.EntityPlayerMP) {
            PortalTransit.send((net.minecraft.entity.player.EntityPlayerMP) e, other, turn, other.arrived.get(e));
        }
        return true;
    }

    @Override protected void writeEntityToNBT(NBTTagCompound tag) {
        tag.setByte("Turn", (byte) turn.ordinal());
        tag.setFloat("Radius", radius);
        tag.setInteger("ExitX", exitX);
        tag.setInteger("ExitY", exitY);
        tag.setInteger("ExitZ", exitZ);
        if (partner != null) {
            tag.setLong("PartnerMost", partner.getMostSignificantBits());
            tag.setLong("PartnerLeast", partner.getLeastSignificantBits());
        }
        if (view != null) tag.setByteArray("View", view);
    }

    @Override protected void readEntityFromNBT(NBTTagCompound tag) {
        turn = PortalTurn.of(tag.getByte("Turn"));
        if (tag.hasKey("Radius")) resize(tag.getFloat("Radius"));
        exitX = tag.getInteger("ExitX");
        exitY = tag.getInteger("ExitY");
        exitZ = tag.getInteger("ExitZ");
        partner = new UUID(tag.getLong("PartnerMost"), tag.getLong("PartnerLeast"));
        view = tag.getByteArray("View");
        if (view.length != BYTES) view = new byte[BYTES];
    }

    @Override public void writeSpawnData(ByteBuf data) {
        data.writeByte(turn.ordinal()).writeFloat(radius).writeInt(exitX).writeInt(exitY).writeInt(exitZ);
        if (view == null) data.writeZero(BYTES);
        else data.writeBytes(view);
        // Append the anchor so existing clients can still read the preview.
        data.writeInt(MathHelper.floor_double(posX)).writeInt((int)Math.round(posY)).writeInt(MathHelper.floor_double(posZ));
    }

    @Override public void readSpawnData(ByteBuf data) {
        turn = PortalTurn.of(data.readByte());
        resize(data.readFloat());
        exitX = data.readInt();
        exitY = data.readInt();
        exitZ = data.readInt();
        view = new byte[BYTES];
        data.readBytes(view);
        if (data.readableBytes() >= 12) anchor(data.readInt(), data.readInt(), data.readInt());
        else anchor(MathHelper.floor_double(posX), (int)Math.round(posY), MathHelper.floor_double(posZ));
    }
}
