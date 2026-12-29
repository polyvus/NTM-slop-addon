package com.example.ntmaddon.item;

import com.example.ntmaddon.entity.EntityStar;
import com.example.ntmaddon.integration.SingularityIntegration;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.util.List;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.StatCollector;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

/** HBM's aim-and-click laser controls, with a star as the only valid target. */
public final class ItemStarDetonator extends Item {
    private static final double RANGE = 500.0;

    public ItemStarDetonator() {
        setUnlocalizedName("ntm_addon.star_detonator");
        setTextureName("hbm:detonator_laser");
        setFull3D();
        setMaxStackSize(1);
    }

    @Override @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, EntityPlayer player, List lines, boolean advanced) {
        lines.add(StatCollector.translateToLocal("item.ntm_addon.star_detonator.nova"));
        lines.add(StatCollector.translateToLocal("item.ntm_addon.star_detonator.collapse"));
    }

    @Override public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        Vec3 eye = Vec3.createVectorHelper(player.posX, player.posY - player.yOffset + player.getEyeHeight(), player.posZ);
        Vec3 look = player.getLook(1F).normalize();
        if (world.isRemote) {
            for (int i = 0; i < 15; i++) {
                double d = 0.6 + world.rand.nextDouble() * 15;
                world.spawnParticle("reddust", eye.xCoord + look.xCoord * d, eye.yCoord + look.yCoord * d,
                        eye.zCoord + look.zCoord * d, 0, 0, 0);
            }
            return stack;
        }
        EntityStar target = findTarget(world, eye, look);
        boolean collapse = player.isSneaking();
        boolean success = false;
        if (target != null) {
            try {
                if (collapse) {
                    success = SingularityIntegration.collapse(world, target.posX, target.centerY(), target.posZ);
                    if (success) target.setDead();
                } else {
                    success = supernova(target);
                }
            } catch (ReflectiveOperationException ex) {
                FMLLog.warning("[NTM Addon] HBM star detonation unavailable: %s", ex);
            }
        }
        world.playSoundAtEntity(player, success ? "hbm:item.techBleep" : "hbm:item.techBoop", 1F, 1F);
        String result = success ? (collapse ? "collapsed" : "supernova") : (target == null ? "miss" : "blocked");
        report(player, result, success);
        return stack;
    }

    // Intersect the actual stellar spheres, not their coronas or the corners of their hitboxes.
    static EntityStar findTarget(World world, Vec3 eye, Vec3 look) {
        EntityStar closest = null;
        double limit = RANGE;
        for (Object candidate : world.loadedEntityList) {
            if (!(candidate instanceof EntityStar)) continue;
            EntityStar star = (EntityStar) candidate;
            if (!star.canBeCollidedWith()) continue;
            double x = star.posX - eye.xCoord, y = star.centerY() - eye.yCoord, z = star.posZ - eye.zCoord;
            double along = x * look.xCoord + y * look.yCoord + z * look.zCoord;
            double radius = star.getType().radius();
            double chordSq = radius * radius - (x * x + y * y + z * z - along * along);
            if (chordSq < 0) continue;
            double halfChord = Math.sqrt(chordSq);
            if (along + halfChord < 0) continue;
            double hit = Math.max(0, along - halfChord);
            if (hit <= limit) {
                closest = star;
                limit = hit;
            }
        }
        if (closest == null) return null;
        // Vanilla 1.7.10 stops a trace after 200 block steps. Split long laser shots.
        // The block trace mutates its starting vector.
        Vec3 start = eye.addVector(0, 0, 0);
        for (double d = 0; d < limit; d += 96) {
            double end = Math.min(d + 96, limit);
            Vec3 next = eye.addVector(look.xCoord * end, look.yCoord * end, look.zCoord * end);
            if (world.func_147447_a(start, next, false, false, false) != null) return null;
            start = next;
        }
        return closest;
    }

    private static boolean supernova(EntityStar star) throws ReflectiveOperationException {
        World world = star.worldObj;
        int radius = Class.forName("com.hbm.config.BombConfig").getField("fleijaRadius").getInt(null);
        if (radius <= 0) return false;
        // Use the same explosion factory and cancellation checks as HBM's NukeFleija.
        Entity explosion = (Entity) Class.forName("com.hbm.entity.logic.EntityNukeExplosionMK3")
                .getMethod("statFacFleija", World.class, double.class, double.class, double.class, int.class)
                .invoke(null, world, star.posX, star.centerY(), star.posZ, radius);
        if (explosion == null) return false;
        if (explosion.isDead || !world.spawnEntityInWorld(explosion)) {
            // HBM acquires a chunk ticket in the constructor, before protection checks.
            explosion.getClass().getMethod("clearChunkLoader").invoke(explosion);
            return false;
        }
        star.beginSupernova(radius);
        world.playSoundEffect(star.posX, star.centerY(), star.posZ, "random.explode", 4F, 0.65F);
        return true;
    }

    private static void report(EntityPlayer player, String result, boolean success) {
        IChatComponent message = new ChatComponentTranslation("message.ntm_addon.star." + result);
        message.getChatStyle().setColor(success ? EnumChatFormatting.YELLOW : EnumChatFormatting.RED);
        try {
            int id = Class.forName("com.hbm.main.ServerProxy").getField("ID_DETONATOR").getInt(null);
            Object packet = Class.forName("com.hbm.packet.toclient.PlayerInformPacket")
                    .getConstructor(IChatComponent.class, int.class).newInstance(message, id);
            Object network = Class.forName("com.hbm.packet.PacketDispatcher").getField("wrapper").get(null);
            network.getClass().getMethod("sendTo", IMessage.class, EntityPlayerMP.class).invoke(network, packet, player);
        } catch (ReflectiveOperationException ex) {
            player.addChatMessage(message);
        }
    }
}
