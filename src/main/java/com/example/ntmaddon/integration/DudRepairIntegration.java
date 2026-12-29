package com.example.ntmaddon.integration;

import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.network.NetworkRegistry.TargetPoint;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import java.lang.reflect.Field;
import net.minecraft.block.Block;
import com.example.ntmaddon.registry.BlockRegistry;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.StatCollector;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.ChunkWatchEvent;

/** Reflection-only HBM bridge for repairing HBM duds into addon fixed-dud blocks. */
public final class DudRepairIntegration {
    private static RepairIngredient[][] repairRecipes;
    private static Block crashedDudBlock;
    private static Item blowtorch;
    private static Item acetyleneTorch;
    private static Class<?> blowtorchClass;
    private static Object gasFluid;
    private static Object hydrocarbonFluid;
    private static Object oxygenFluid;
    private static Class<?> fluidTypeClass;
    private static final String REPAIRED_ITEM_TAG = "ntmAddonRepairedDud";

    private DudRepairIntegration() { }

    public static void init() {
        try {
            DudRepairSync.register();
            Class<?> blocks = Class.forName("com.hbm.blocks.ModBlocks");
            crashedDudBlock = readStatic(blocks, "crashed_balefire", Block.class);

            Class<?> items = Class.forName("com.hbm.items.ModItems");
            blowtorch = readStatic(items, "blowtorch", Item.class);
            acetyleneTorch = readStatic(items, "acetylene_torch", Item.class);
            loadRepairRecipes(items);
            blowtorchClass = Class.forName("com.hbm.items.tool.ItemBlowtorch");
            Class<?> fluids = Class.forName("com.hbm.inventory.fluid.Fluids");
            gasFluid = fluids.getField("GAS").get(null);
            hydrocarbonFluid = fluids.getField("UNSATURATEDS").get(null);
            oxygenFluid = fluids.getField("OXYGEN").get(null);
            fluidTypeClass = Class.forName("com.hbm.inventory.fluid.FluidType");

            if (crashedDudBlock == null || repairRecipes == null) {
                throw new IllegalStateException("HBM dud block or repair ingredients were not registered");
            }
            setBlockHardness(crashedDudBlock, 3.0F);
            crashedDudBlock.setHarvestLevel("pickaxe", 2);
            MinecraftForge.EVENT_BUS.register(new DudRepairIntegration());
        } catch (ClassNotFoundException absent) {
            // HBM is optional. The addon can run by itself.
        } catch (Exception error) {
            FMLLog.warning("[NTM Addon] Could not enable HBM dud repairs: %s", error.toString());
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T readStatic(Class<?> owner, String name, Class<T> expected) throws Exception {
        Field field = owner.getField(name);
        Object value = field.get(null);
        return expected.isInstance(value) ? (T) value : null;
    }

    private static void setBlockHardness(Block block, float hardness) throws Exception {
        Field field;
        try {
            field = Block.class.getDeclaredField("blockHardness");
        } catch (NoSuchFieldException deobfuscatedNameMissing) {
            field = Block.class.getDeclaredField("field_149782_v");
        }
        field.setAccessible(true);
        field.setFloat(block, hardness);
    }

    private static void loadRepairRecipes(Class<?> items) throws Exception {
        Item chemicalDye = requireItem(items, "chemical_dye");
        Item circuit = requireItem(items, "circuit");
        Item secretItem = requireItem(items, "item_secret");

        int green = enumOrdinal("com.hbm.items.machine.ItemChemicalDye$EnumChemDye", "GREEN");
        int yellow = enumOrdinal("com.hbm.items.machine.ItemChemicalDye$EnumChemDye", "YELLOW");
        int blue = enumOrdinal("com.hbm.items.machine.ItemChemicalDye$EnumChemDye", "BLUE");
        int militaryCircuit = enumOrdinal("com.hbm.items.machine.ItemCircuit$EnumCircuitType", "ADVANCED");
        int controlUnit = enumOrdinal("com.hbm.items.machine.ItemCircuit$EnumCircuitType", "CONTROLLER");
        int compositionSb26 = enumOrdinal("com.hbm.items.ItemEnums$EnumSecretType", "CANISTER");
        int proprietaryControlUnit = enumOrdinal("com.hbm.items.ItemEnums$EnumSecretType", "CONTROLLER");
        int weldedSteel = materialId("MAT_STEEL");

        repairRecipes = new RepairIngredient[4][];
        repairRecipes[0] = new RepairIngredient[] {
                ingredient(chemicalDye, green, 2), ingredient(secretItem, compositionSb26, 8),
                ingredient(secretItem, proprietaryControlUnit, 4), ingredient(requireItem(items, "powder_balefire"), 0, 1)
        };
        repairRecipes[1] = new RepairIngredient[] {
                ingredient(chemicalDye, green, 2), ingredient(requireItem(items, "plate_welded"), weldedSteel, 8),
                ingredient(circuit, militaryCircuit, 4), ingredient(requireItem(items, "ball_dynamite"), 0, 16)
        };
        repairRecipes[2] = new RepairIngredient[] {
                ingredient(chemicalDye, yellow, 2), ingredient(circuit, controlUnit, 2),
                ingredient(requireItem(items, "neutron_reflector"), 0, 4),
                ingredient(requireItem(items, "billet_pu239"), 0, 4)
        };
        repairRecipes[3] = new RepairIngredient[] {
                ingredient(chemicalDye, blue, 2), ingredient(circuit, controlUnit, 2),
                ingredient(requireItem(items, "neutron_reflector"), 0, 4),
                ingredient(requireItem(items, "billet_pu239"), 0, 4),
                ingredient(requireItem(items, "ingot_co60"), 0, 4)
        };
    }

    private static Item requireItem(Class<?> items, String fieldName) throws Exception {
        Item item = readStatic(items, fieldName, Item.class);
        if (item == null) throw new IllegalStateException("HBM item not registered: " + fieldName);
        return item;
    }

    private static int enumOrdinal(String className, String enumName) throws Exception {
        Class<?> enumClass = Class.forName(className);
        Object[] values = enumClass.getEnumConstants();
        for (Object value : values) {
            if (((Enum<?>) value).name().equals(enumName)) return ((Enum<?>) value).ordinal();
        }
        throw new IllegalStateException("HBM enum constant missing: " + className + "." + enumName);
    }

    private static int materialId(String materialName) throws Exception {
        Class<?> materials = Class.forName("com.hbm.inventory.material.Mats");
        Object material = materials.getField(materialName).get(null);
        return material.getClass().getField("id").getInt(material);
    }

    private static RepairIngredient ingredient(Item item, int metadata, int count) {
        return new RepairIngredient(item, metadata, count);
    }

    private static RepairIngredient[] getRecipe(int metadata) {
        if (repairRecipes == null || repairRecipes.length == 0) return new RepairIngredient[0];
        if (metadata < 0 || metadata >= repairRecipes.length) metadata = 0;
        return repairRecipes[metadata];
    }

    public static boolean isWeldingTool(Item item) {
        return item != null && ((blowtorchClass != null && blowtorchClass.isInstance(item))
                || item == blowtorch || item == acetyleneTorch);
    }

    public static boolean isDud(Block block) {
        return crashedDudBlock != null && block == crashedDudBlock;
    }

    public static Block getDudBlock() { return crashedDudBlock; }

    public static void markFixed(net.minecraft.world.World world, int x, int y, int z, int facing) {
        DudRepairState.markRepaired(world, x, y, z, facing);
        replaceWithQuietTile(world, x, y, z);
        world.markBlockForUpdate(x, y, z);
    }

    public static Item getDudItem() {
        return crashedDudBlock == null ? null : Item.getItemFromBlock(crashedDudBlock);
    }

    public static boolean isRepairedDudItem(ItemStack stack) {
        return stack != null && BlockRegistry.repairedDud != null
                && stack.getItem() == Item.getItemFromBlock(BlockRegistry.repairedDud);
    }

    /** Adds the four HBM dud variants to the addon tab with repaired-state item data. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void addRepairedDudCreativeItems(List items) {
        if (BlockRegistry.repairedDud == null) return;
        Item dudItem = Item.getItemFromBlock(BlockRegistry.repairedDud);
        if (dudItem == null) return;

        for (int metadata = 0; metadata < 4; metadata++) {
            items.add(new ItemStack(dudItem, 1, metadata));
        }
    }

    private static void markRepairedItem(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) tag = new NBTTagCompound();
        tag.setBoolean(REPAIRED_ITEM_TAG, true);
        stack.setTagCompound(tag);
        stack.setStackDisplayName(StatCollector.translateToLocal("item.ntm_addon.fixed_dud.name"));
    }

    @SubscribeEvent
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.action == PlayerInteractEvent.Action.RIGHT_CLICK_AIR && !event.world.isRemote
                && event.entityPlayer.getHeldItem() != null
                && event.entityPlayer.getHeldItem().getItem().getClass().getName()
                .equals("com.hbm.items.tool.ItemDetonator")) {
            detonateFixedDud(event.entityPlayer.getHeldItem(), event.world);
        }
        if (event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK || event.world.isRemote) return;
        if (!isDud(event.world.getBlock(event.x, event.y, event.z))) return;
        if (DudRepairState.isRepaired(event.world, event.x, event.y, event.z)) return;

        EntityPlayer player = event.entityPlayer;
        int dudMetadata = event.world.getBlockMetadata(event.x, event.y, event.z);
        ItemStack held = player.getHeldItem();
        if (held == null || !isWeldingTool(held.getItem()) || !hasRepairMaterials(player, dudMetadata)
                || !hasWeldingFuel(held)) return;

        if (!player.capabilities.isCreativeMode) {
            if (!consumeWeldingFuel(held)) return;
            consumeRepairMaterials(player, dudMetadata);
        }
        player.inventoryContainer.detectAndSendChanges();
        DudRepairState.markRepaired(event.world, event.x, event.y, event.z, facingFromYaw(player.rotationYaw));
        event.world.setBlock(event.x, event.y, event.z, BlockRegistry.repairedDud, dudMetadata, 3);
        replaceWithQuietTile(event.world, event.x, event.y, event.z);
        event.world.markBlockForUpdate(event.x, event.y, event.z);
        if (event.world.getBlock(event.x, event.y, event.z) == BlockRegistry.repairedDud) {
            sendRepairSparks(event);
        }
        event.useBlock = Event.Result.DENY;
    }

    private static void sendRepairSparks(PlayerInteractEvent event) {
        try {
            // PlayerInteractEvent lacks the fractional hit coordinates passed to ItemBlowtorch.onItemUse.
            EntityPlayer player = event.entityPlayer;
            Vec3 eye = Vec3.createVectorHelper(player.posX, player.posY + player.getEyeHeight(), player.posZ);
            Vec3 look = player.getLook(1.0F);
            MovingObjectPosition hit = BlockRegistry.repairedDud.collisionRayTrace(event.world, event.x, event.y, event.z,
                    eye, eye.addVector(look.xCoord * 8, look.yCoord * 8, look.zCoord * 8));
            ForgeDirection face = ForgeDirection.getOrientation(event.face);
            Vec3 point = hit != null && hit.sideHit == event.face ? hit.hitVec : Vec3.createVectorHelper(
                    event.x + 0.5D + face.offsetX * 0.5D, event.y + 0.5D + face.offsetY * 0.5D,
                    event.z + 0.5D + face.offsetZ * 0.5D);

            NBTTagCompound data = new NBTTagCompound();
            data.setString("type", "tau");
            data.setByte("count", (byte) 10);
            Object packet = Class.forName("com.hbm.packet.toclient.AuxParticlePacketNT")
                    .getConstructor(NBTTagCompound.class, double.class, double.class, double.class)
                    .newInstance(data, point.xCoord, point.yCoord, point.zCoord);
            Class.forName("com.hbm.handler.threading.PacketThreading")
                    .getMethod("createAllAroundThreadedPacket", IMessage.class, TargetPoint.class)
                    .invoke(null, packet, new TargetPoint(event.world.provider.dimensionId, event.x, event.y, event.z, 50));
        } catch (Exception error) {
            FMLLog.warning("[NTM Addon] Could not display dud repair sparks: %s", error);
        }
    }

    private static void detonateFixedDud(ItemStack detonator, net.minecraft.world.World world) {
        try {
            NBTTagCompound tag = detonator.getTagCompound();
            if (tag == null || crashedDudBlock == null) return;
            int x = tag.getInteger("x"), y = tag.getInteger("y"), z = tag.getInteger("z");
            if (world.getBlock(x, y, z) != BlockRegistry.repairedDud) return;
            crashedDudBlock.getClass().getMethod("explode", net.minecraft.world.World.class,
                    int.class, int.class, int.class).invoke(crashedDudBlock, world, x, y, z);
        } catch (Exception error) {
            FMLLog.warning("[NTM Addon] Could not detonate fixed dud: %s", error.toString());
        }
    }

    @SubscribeEvent
    public void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        if (!isDud(event.block)) return;
        event.newSpeed = event.entityPlayer.capabilities.isCreativeMode
                || DudRepairState.isRepaired(event.entityPlayer.worldObj, event.x, event.y, event.z)
                ? event.originalSpeed : 0.0F;
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.block == BlockRegistry.repairedDud) {
            DudRepairState.clear(event.world, event.x, event.y, event.z);
            return;
        }
        if (!isDud(event.block)) return;
        if (event.getPlayer().capabilities.isCreativeMode) {
            DudRepairState.clear(event.world, event.x, event.y, event.z);
            return;
        }
        if (!DudRepairState.isRepaired(event.world, event.x, event.y, event.z)) {
            event.setCanceled(true);
            return;
        }
    }

    @SubscribeEvent
    public void onHarvestDrops(BlockEvent.HarvestDropsEvent event) {
        if (event.block == BlockRegistry.repairedDud) return;
        if (!isDud(event.block) || !DudRepairState.isRepaired(event.world, event.x, event.y, event.z)) return;

        Item dudItem = Item.getItemFromBlock(crashedDudBlock);
        if (dudItem != null) {
            ItemStack drop = new ItemStack(dudItem, 1, event.blockMetadata);
            markRepairedItem(drop);
            event.drops.clear();
            event.drops.add(drop);
            event.dropChance = 1.0F;
        }
        DudRepairState.clear(event.world, event.x, event.y, event.z);
    }

    @SubscribeEvent
    public void onPlace(BlockEvent.PlaceEvent event) {
        if (event.placedBlock == BlockRegistry.repairedDud) {
            if (!event.world.isRemote) markFixed(event.world, event.x, event.y, event.z,
                    facingFromYaw(event.player.rotationYaw));
            return;
        }
        if (!isDud(event.placedBlock)) return;
        boolean repairedItem = event.itemInHand != null && event.itemInHand.hasTagCompound()
                && event.itemInHand.getTagCompound().getBoolean(REPAIRED_ITEM_TAG);
        if (!repairedItem) {
            if (event.world.isRemote) {
                DudRepairState.setClientFlag(event.world.provider.dimensionId, event.x, event.y, event.z, false, -1);
            } else {
                DudRepairState.clear(event.world, event.x, event.y, event.z);
            }
            return;
        }

        int facing = facingFromYaw(event.player.rotationYaw);
        if (event.world.isRemote) {
            DudRepairState.setClientFlag(event.world.provider.dimensionId, event.x, event.y, event.z, true, facing);
            return;
        }
        int metadata = event.world.getBlockMetadata(event.x, event.y, event.z);
        DudRepairState.markRepaired(event.world, event.x, event.y, event.z, facing);
        event.world.setBlock(event.x, event.y, event.z, BlockRegistry.repairedDud, metadata, 3);
        replaceWithQuietTile(event.world, event.x, event.y, event.z);
        event.world.markBlockForUpdate(event.x, event.y, event.z);
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load event) {
        if (event.world.isRemote || crashedDudBlock == null) return;
        for (int[] pos : DudRepairState.getRepairedPositionsInChunk(event.world,
                event.getChunk().xPosition, event.getChunk().zPosition)) {
            if (isDud(event.world.getBlock(pos[0], pos[1], pos[2]))) {
                int metadata = event.world.getBlockMetadata(pos[0], pos[1], pos[2]);
                event.world.setBlock(pos[0], pos[1], pos[2], BlockRegistry.repairedDud, metadata, 3);
                replaceWithQuietTile(event.world, pos[0], pos[1], pos[2]);
            }
        }
    }

    private static void replaceWithQuietTile(net.minecraft.world.World world, int x, int y, int z) {
        if (!(world.getTileEntity(x, y, z) instanceof RepairedDudTileEntity)) {
            world.removeTileEntity(x, y, z);
            world.setTileEntity(x, y, z, new RepairedDudTileEntity());
        }
    }

    private static int facingFromYaw(float yaw) {
        return MathHelper.floor_double(yaw * 4.0F / 360.0F + 0.5D) & 3;
    }

    @SubscribeEvent
    public void onChunkWatched(ChunkWatchEvent.Watch event) {
        DudRepairState.syncChunk(event.player.worldObj, event.chunk.chunkXPos, event.chunk.chunkZPos, event.player);
    }

    public static boolean hasRepairMaterials(EntityPlayer player, int dudMetadata) {
        if (player.capabilities.isCreativeMode) return true;
        for (RepairIngredient ingredient : getRecipe(dudMetadata)) {
            if (countInventory(player, ingredient.item, ingredient.metadata) < ingredient.count) return false;
        }
        return true;
    }

    public static boolean hasWeldingFuel(ItemStack tool) {
        if (tool == null) return false;
        try {
            if (tool.getItem() == blowtorch) return getFill(tool, gasFluid) >= 250;
            if (tool.getItem() == acetyleneTorch) {
                return getFill(tool, hydrocarbonFluid) >= 20 && getFill(tool, oxygenFluid) >= 10;
            }
        } catch (Exception error) {
            FMLLog.warning("[NTM Addon] Could not read HBM welding-tool fuel: %s", error.toString());
        }
        return false;
    }

    private static int countInventory(EntityPlayer player, Item item, int metadata) {
        int found = 0;
        for (int i = 0; i < player.inventory.mainInventory.length; i++) {
            ItemStack stack = player.inventory.mainInventory[i];
            if (stack != null && stack.getItem() == item && stack.getItemDamage() == metadata) found += stack.stackSize;
        }
        return found;
    }

    private static void consumeRepairMaterials(EntityPlayer player, int dudMetadata) {
        for (RepairIngredient ingredient : getRecipe(dudMetadata)) {
            int remaining = ingredient.count;
            for (int i = 0; i < player.inventory.mainInventory.length && remaining > 0; i++) {
                ItemStack stack = player.inventory.mainInventory[i];
                if (stack == null || stack.getItem() != ingredient.item
                        || stack.getItemDamage() != ingredient.metadata) continue;
                int amount = Math.min(remaining, stack.stackSize);
                stack.stackSize -= amount;
                remaining -= amount;
                if (stack.stackSize <= 0) player.inventory.mainInventory[i] = null;
            }
        }
    }

    private static int getFill(ItemStack tool, Object fluid) throws Exception {
        return ((Number) blowtorchClass.getMethod("getFill", ItemStack.class, fluidTypeClass)
                .invoke(tool.getItem(), tool, fluid)).intValue();
    }

    private static boolean consumeWeldingFuel(ItemStack tool) {
        try {
            if (tool.getItem() == blowtorch) {
                setFill(tool, gasFluid, getFill(tool, gasFluid) - 250);
            } else if (tool.getItem() == acetyleneTorch) {
                setFill(tool, hydrocarbonFluid, getFill(tool, hydrocarbonFluid) - 20);
                setFill(tool, oxygenFluid, getFill(tool, oxygenFluid) - 10);
            } else {
                return false;
            }
            return true;
        } catch (Exception error) {
            FMLLog.warning("[NTM Addon] Could not consume HBM welding-tool fuel: %s", error.toString());
            return false;
        }
    }

    private static void setFill(ItemStack tool, Object fluid, int amount) throws Exception {
        blowtorchClass.getMethod("setFill", ItemStack.class, fluidTypeClass, int.class)
                .invoke(tool.getItem(), tool, fluid, amount);
    }

    public static List<String> getRepairTooltip(ItemStack tool, int dudMetadata) {
        List<String> lines = new ArrayList<String>();
        lines.add(EnumChatFormatting.GOLD + "Repair with:");
        for (RepairIngredient ingredient : getRecipe(dudMetadata)) {
            lines.add("- " + new ItemStack(ingredient.item, 1, ingredient.metadata).getDisplayName()
                    + " x" + ingredient.count);
        }
        if (tool == null) return lines;

        try {
            if (tool.getItem() == blowtorch) {
                lines.add("- " + getLocalizedFluidName(gasFluid) + " 250 mB");
            } else if (tool.getItem() == acetyleneTorch) {
                lines.add("- " + getLocalizedFluidName(hydrocarbonFluid) + " 20 mB");
                lines.add("- " + getLocalizedFluidName(oxygenFluid) + " 10 mB");
            }
        } catch (Exception error) {
            FMLLog.warning("[NTM Addon] Could not format HBM welding-tool repair hint: %s", error.toString());
        }
        return lines;
    }

    private static String getLocalizedFluidName(Object fluid) throws Exception {
        return (String) fluidTypeClass.getMethod("getLocalizedName").invoke(fluid);
    }

    private static final class RepairIngredient {
        private final Item item;
        private final int metadata;
        private final int count;

        private RepairIngredient(Item item, int metadata, int count) {
            this.item = item;
            this.metadata = metadata;
            this.count = count;
        }
    }
}
