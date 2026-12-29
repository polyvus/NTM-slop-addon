package com.example.ntmaddon.integration;

import java.util.HashSet;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.storage.MapStorage;

/** Persistent per-dimension repair flags; the original HBM dud metadata stays intact. */
public class DudRepairState extends WorldSavedData {
    private static final String DATA_NAME = "ntm_addon_dud_repairs";
    private final Set<String> repairedPositions = new HashSet<String>();
    private static final Set<String> clientPositions = new HashSet<String>();
    private final Map<String, Integer> repairedFacings = new HashMap<String, Integer>();
    private static final Map<String, Integer> clientFacings = new HashMap<String, Integer>();

    public DudRepairState() {
        super(DATA_NAME);
    }

    public DudRepairState(String name) {
        super(name);
    }

    public static boolean isRepaired(World world, int x, int y, int z) {
        if (world.isRemote) {
            synchronized (clientPositions) {
                return clientPositions.contains(clientKey(world, x, y, z));
            }
        }
        return get(world).repairedPositions.contains(key(x, y, z));
    }

    public static int getFacing(World world, int x, int y, int z) {
        String position = key(x, y, z);
        if (world.isRemote) {
            synchronized (clientPositions) {
                Integer facing = clientFacings.get(clientKey(world, x, y, z));
                return facing == null ? -1 : facing.intValue();
            }
        }
        Integer facing = get(world).repairedFacings.get(position);
        return facing == null ? -1 : facing.intValue();
    }

    public static List<int[]> getRepairedPositionsInChunk(World world, int chunkX, int chunkZ) {
        List<int[]> positions = new ArrayList<int[]>();
        DudRepairState data = get(world);
        for (String position : data.repairedPositions) {
            String[] parts = position.split(",");
            int x = Integer.parseInt(parts[0]);
            int y = Integer.parseInt(parts[1]);
            int z = Integer.parseInt(parts[2]);
            if ((x >> 4) == chunkX && (z >> 4) == chunkZ) positions.add(new int[] {x, y, z});
        }
        return positions;
    }

    public static void markRepaired(World world, int x, int y, int z) {
        markRepaired(world, x, y, z, -1);
    }

    public static void markRepaired(World world, int x, int y, int z, int facing) {
        DudRepairState data = get(world);
        String position = key(x, y, z);
        data.repairedPositions.add(position);
        if (facing >= 0 && facing < 4) data.repairedFacings.put(position, facing);
        else data.repairedFacings.remove(position);
        data.markDirty();
        DudRepairSync.send(world, x, y, z, true, facing);
    }

    public static void clear(World world, int x, int y, int z) {
        DudRepairState data = get(world);
        if (data.repairedPositions.remove(key(x, y, z))) {
            data.repairedFacings.remove(key(x, y, z));
            data.markDirty();
            DudRepairSync.send(world, x, y, z, false, -1);
        }
    }

    public static void setClientFlag(int dimension, int x, int y, int z, boolean repaired, int facing) {
        String key = dimension + ":" + x + "," + y + "," + z;
        synchronized (clientPositions) {
            if (repaired) {
                clientPositions.add(key);
                if (facing >= 0 && facing < 4) clientFacings.put(key, facing);
                else clientFacings.remove(key);
            } else {
                clientPositions.remove(key);
                clientFacings.remove(key);
            }
        }
    }

    public static void syncChunk(World world, int chunkX, int chunkZ, net.minecraft.entity.player.EntityPlayerMP player) {
        DudRepairState data = get(world);
        for (String position : new HashSet<String>(data.repairedPositions)) {
            String[] parts = position.split(",");
            int x = Integer.parseInt(parts[0]);
            int y = Integer.parseInt(parts[1]);
            int z = Integer.parseInt(parts[2]);
            if ((x >> 4) == chunkX && (z >> 4) == chunkZ) {
                DudRepairSync.sendToPlayer(world, x, y, z, true, getFacing(world, x, y, z), player);
            }
        }
    }

    private static DudRepairState get(World world) {
        MapStorage storage = world.perWorldStorage;
        DudRepairState data = (DudRepairState) storage.loadData(DudRepairState.class, DATA_NAME);
        if (data == null) {
            data = new DudRepairState();
            storage.setData(DATA_NAME, data);
        }
        return data;
    }

    private static String key(int x, int y, int z) {
        return x + "," + y + "," + z;
    }

    private static String clientKey(World world, int x, int y, int z) {
        return world.provider.dimensionId + ":" + key(x, y, z);
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        repairedPositions.clear();
        repairedFacings.clear();
        NBTTagList list = tag.getTagList("repaired", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound entry = list.getCompoundTagAt(i);
            String position = entry.getString("pos");
            repairedPositions.add(position);
            int facing = entry.getInteger("facing");
            if (entry.hasKey("facing") && facing >= 0 && facing < 4) repairedFacings.put(position, facing);
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        NBTTagList list = new NBTTagList();
        for (String position : repairedPositions) {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setString("pos", position);
            Integer facing = repairedFacings.get(position);
            if (facing != null) entry.setInteger("facing", facing.intValue());
            list.appendTag(entry);
        }
        tag.setTag("repaired", list);
    }
}
