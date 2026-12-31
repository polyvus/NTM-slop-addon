package com.example.ntmaddon.item;

import com.example.ntmaddon.NTMAddon;
import com.example.ntmaddon.entity.EntityWormhole;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.util.List;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.MathHelper;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

public final class ItemWormholeWand extends Item {
    private static final String SELECTION = "WormholePoints";

    public ItemWormholeWand() {
        setUnlocalizedName(NTMAddon.MOD_ID + ".wormhole_wand");
        setTextureName(NTMAddon.MOD_ID + ":wand_w");
        setFull3D();
        setMaxStackSize(1);
    }

    public static final int MIN_STEPS = 3, MAX_STEPS = 20;
    public static int steps(float radius) {
        return MathHelper.clamp_int(Math.round(radius * 2), MIN_STEPS, MAX_STEPS);
    }

    public static void setRadius(ItemStack wand, EntityPlayer player, int size) {
        if (!wand.hasTagCompound()) wand.setTagCompound(new NBTTagCompound());
        wand.getTagCompound().setFloat("Radius", MathHelper.clamp_int(size, MIN_STEPS, MAX_STEPS) * 0.5F);
        player.inventory.markDirty();
    }

    public static float radius(ItemStack stack) {
        return stack.hasTagCompound() && stack.getTagCompound().hasKey("Radius")
                ? steps(stack.getTagCompound().getFloat("Radius")) * 0.5F : EntityWormhole.RADIUS;
    }

    private static NBTTagCompound selection(ItemStack stack) {
        NBTTagCompound root = stack.getTagCompound();
        return root != null && root.hasKey(SELECTION, 10) ? root.getCompoundTag(SELECTION) : null;
    }

    private static void clear(ItemStack stack) {
        NBTTagCompound root = stack.getTagCompound();
        if (root == null) return;
        root.removeTag(SELECTION);
        if (root.hasNoTags()) stack.setTagCompound(null);
    }

    private static String point(NBTTagCompound tag, String key) {
        return tag.getInteger(key + "X") + ", " + tag.getInteger(key + "Y") + ", " + tag.getInteger(key + "Z");
    }

    @Override @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, EntityPlayer player, List lines, boolean advanced) {
        lines.add("Right-click air to set radius (" + radius(stack) + " blocks)");
        lines.add(StatCollector.translateToLocal("item.ntm_addon.wormhole_wand.scroll"));
        lines.add(StatCollector.translateToLocal("item.ntm_addon.wormhole_wand.select"));
        lines.add(StatCollector.translateToLocal("item.ntm_addon.wormhole_wand.facing"));
        lines.add(StatCollector.translateToLocal("item.ntm_addon.wormhole_wand.open"));
        lines.add(StatCollector.translateToLocal("item.ntm_addon.wormhole_wand.close"));
        NBTTagCompound tag = selection(stack);
        if (tag != null) {
            lines.add("A  " + point(tag, "A"));
            if (tag.hasKey("BX")) lines.add("B  " + point(tag, "B"));
        }
    }

    @Override public boolean onItemUse(ItemStack stack, EntityPlayer player, World world, int x, int y, int z,
                                       int side, float hitX, float hitY, float hitZ) {
        if (world.isRemote) return true;
        if (player.isSneaking()) {
            open(stack, player, world);
            return true;
        }
        if (!player.canPlayerEdit(x, y, z, side, stack) || !world.canMineBlock(player, x, y, z)
                || !EntityWormhole.clearSite(world, x, y + 1, z)) {
            tell(player, "blocked");
            return true;
        }
        NBTTagCompound tag = selection(stack);
        if (tag == null || tag.hasKey("BX") || tag.getInteger("Dimension") != player.dimension) {
            tag = new NBTTagCompound();
            tag.setInteger("Dimension", player.dimension);
            if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
            stack.getTagCompound().setTag(SELECTION, tag);
        }
        String key = tag.hasKey("AX") ? "B" : "A";
        if ("B".equals(key) && tooClose(stack, tag, x, y + 1, z)) {
            tell(player, "near");
            return true;
        }
        tag.setInteger(key + "Facing", MathHelper.floor_float(player.rotationYaw / 90F + 0.5F) & 3);
        tag.setInteger(key + "X", x);
        tag.setInteger(key + "Y", y + 1);
        tag.setInteger(key + "Z", z);
        tell(player, key, point(tag, key));
        world.playSoundAtEntity(player, "random.orb", 0.5F, "A".equals(key) ? 1F : 1.4F);
        return true;
    }

    private static boolean tooClose(ItemStack stack, NBTTagCompound tag, int x, int y, int z) {
        double dx = (double) x - tag.getInteger("AX"), dy = y - tag.getInteger("AY"), dz = (double) z - tag.getInteger("AZ");
        double spacing = Math.max(4, radius(stack) * 2 + 1);
        return dx * dx + dy * dy + dz * dz < spacing * spacing;
    }

    @Override public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        if (!world.isRemote) {
            if (player.isSneaking()) open(stack, player, world);
            else player.openGui(NTMAddon.instance, 0, world, 0, 0, 0);
        }
        return stack;
    }

    public static boolean open(ItemStack stack, EntityPlayer player, World world) {
        NBTTagCompound tag = selection(stack);
        if (tag == null) return false;
        if (!tag.hasKey("BX") || tag.getInteger("Dimension") != player.dimension) {
            clear(stack);
            tell(player, "reset");
            return true;
        }
        int bx = tag.getInteger("BX"), by = tag.getInteger("BY"), bz = tag.getInteger("BZ");
        if (tooClose(stack, tag, bx, by, bz) || !EntityWormhole.link(player, stack, world,
                tag.getInteger("AX"), tag.getInteger("AY"), tag.getInteger("AZ"), bx, by, bz,
                tag.getInteger("BFacing") - tag.getInteger("AFacing"))) {
            tell(player, "blocked");
            return true;
        }
        clear(stack);
        tell(player, "linked");
        return true;
    }

    public static void tell(EntityPlayer player, String key, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("message.ntm_addon.wormhole." + key, args));
    }

    @Override public void onUpdate(ItemStack stack, World world, Entity holder, int slot, boolean held) {
        if (!world.isRemote || !held || (holder.ticksExisted & 1) != 0) return;
        NBTTagCompound tag = selection(stack);
        if (tag == null || tag.getInteger("Dimension") != holder.dimension) return;
        mark(world, holder, tag, "A");
        if (tag.hasKey("BX")) mark(world, holder, tag, "B");
    }

    private static void mark(World world, Entity holder, NBTTagCompound tag, String key) {
        double x = tag.getInteger(key + "X") + 0.5, y = tag.getInteger(key + "Y"), z = tag.getInteger(key + "Z") + 0.5;
        if (holder.getDistanceSq(x, y, z) > 256) return;
        float angle = holder.ticksExisted * 0.2F;
        world.spawnParticle("happyVillager", x + MathHelper.cos(angle) * 0.4, y + 0.15,
                z + MathHelper.sin(angle) * 0.4, 0, 0, 0);
    }
}
