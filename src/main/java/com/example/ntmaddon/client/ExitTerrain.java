package com.example.ntmaddon.client;

import com.example.ntmaddon.entity.EntityWormhole;
import com.example.ntmaddon.entity.WormholeChunks;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.IWorldAccess;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import static org.lwjgl.opengl.GL11.*;

/** Fill gaps outside the player's render grid using Minecraft's own chunk compiler. */
final class ExitTerrain implements IWorldAccess {
    private static final int RANGE = WormholeChunks.RANGE, WIDTH = RANGE * 2 + 1;
    private static final int MAX_SECTIONS = 384;
    private final Map<ChunkCoordinates, Section> cache = new LinkedHashMap<ChunkCoordinates, Section>(128, 0.75F, true);
    private final int[] covered = new int[WIDTH * WIDTH];
    final List<net.minecraft.tileentity.TileEntity> tiles = new ArrayList<net.minecraft.tileentity.TileEntity>();
    final List<WorldRenderer> visible = new ArrayList<WorldRenderer>();
    private World world;
    private long buildTick = Long.MIN_VALUE;
    private int builds, warmBuilds;
    private final Set<Integer> warmed = new HashSet<Integer>();

    private static final class Section {
        final int lists;
        final Chunk chunk;
        final WorldRenderer renderer;
        long used, savedUntil = Long.MIN_VALUE;

        Section(World world, Chunk chunk, int x, int y, int z) {
            this.chunk = chunk;
            lists = glGenLists(3);
            renderer = new WorldRenderer(world, new ArrayList(), x, y, z, lists);
            renderer.markDirty();
        }

        void release() {
            renderer.stopRendering();
            glDeleteLists(lists, 3);
        }
    }

    void release() {
        if (world != null) world.removeWorldAccess(this);
        world = null;
        visible.clear();
        tiles.clear();
        for (Section section : cache.values()) section.release();
        cache.clear();
        buildTick = Long.MIN_VALUE;
    }

    void discardIdle() {
        if (world != null && world.getTotalWorldTime() - buildTick > 80) release();
    }

    // On a long crossing vanilla repositions its render grid before the first
    // rebuild. Reuse just the still-missing sections from the live exit view.
    boolean missingAtArrival(WorldRenderer[] grid, double x, double y, double z) {
        visible.clear();
        if (cache.isEmpty()) return false;
        int cx = (int)Math.floor(x/16), cz = (int)Math.floor(z/16);
        Arrays.fill(covered, 0);
        for (WorldRenderer wr : grid) {
            if (wr == null || (wr.skipRenderPass[0] && wr.skipRenderPass[1])) continue;
            int dx = (wr.posX >> 4) - cx, dz = (wr.posZ >> 4) - cz;
            if (Math.abs(dx) <= RANGE && Math.abs(dz) <= RANGE)
                covered[(dx+RANGE)*WIDTH + dz+RANGE] |= 1 << (wr.posY >> 4);
        }
        for (Section section : cache.values()) {
            WorldRenderer wr = section.renderer;
            int dx = (wr.posX >> 4) - cx, dz = (wr.posZ >> 4) - cz;
            if (Math.abs(dx) > RANGE || Math.abs(dz) > RANGE || wr.needsUpdate || !section.chunk.isChunkLoaded) continue;
            if ((covered[(dx+RANGE)*WIDTH + dz+RANGE] & (1 << (wr.posY >> 4))) != 0) continue;
            if (world.getChunkFromChunkCoords(cx+dx,cz+dz) == section.chunk) visible.add(wr);
        }
        return !visible.isEmpty();
    }

    /** Radius of contiguous client terrain. A blank chunk is not an empty section. */
    static int loaded(EntityWormhole mouth, int limit) {
        int cx = mouth.exitX() >> 4, cz = mouth.exitZ() >> 4;
        for (int r = 0; r <= limit; r++) {
            for (int a = -r; a <= r; a++) {
                if (missing(mouth, cx+a, cz-r) || missing(mouth, cx+a, cz+r)) return r-1;
                if (Math.abs(a) < r && (missing(mouth, cx-r, cz+a) || missing(mouth, cx+r, cz+a))) return r-1;
            }
        }
        return limit;
    }

    private static boolean missing(EntityWormhole mouth, int cx, int cz) {
        Chunk chunk = mouth.worldObj.getChunkFromChunkCoords(cx,cz);
        return !chunk.isChunkLoaded || chunk.isEmpty();
    }

    private boolean makeRoom(long tick) {
        if (cache.size() < MAX_SECTIONS) return true;
        Iterator<Section> it = cache.values().iterator();
        Section oldest = it.next();
        if (tick - oldest.used <= 1) return false;
        oldest.release();
        it.remove();
        return true;
    }

    // A long crossing drops the old vanilla grid before the server can send
    // the return view. Keep real block meshes around the entry in the same
    // bounded section cache as the remote terrain, with two builds per tick.
    void warmEntry(EntityWormhole mouth) {
        if (world != mouth.worldObj || builds >= 8 || warmBuilds >= 2) return;
        int cx = (int)Math.floor(mouth.posX/16), cz = (int)Math.floor(mouth.posZ/16);
        if (Math.max(Math.abs(cx-(mouth.exitX() >> 4)), Math.abs(cz-(mouth.exitZ() >> 4))) <= RANGE) return;
        if (!warmed.add(mouth.getEntityId())) return;
        int cy = (int)mouth.posY >> 4;
        for (int r = 0; r <= 1; r++) {
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                Chunk chunk = world.getChunkFromChunkCoords(cx+dx,cz+dz);
                if (!chunk.isChunkLoaded || chunk.isEmpty()) continue;
                ExtendedBlockStorage[] levels = chunk.getBlockStorageArray();
                for (int i = Math.max(0,cy-1); i <= cy+1 && i < levels.length; i++) {
                    if (levels[i] == null || levels[i].isEmpty()) continue;
                    Section s = section(chunk,(cx+dx)<<4,i<<4,(cz+dz)<<4,true);
                    if (s != null) s.savedUntil = buildTick + 40;
                }
            }
        }
    }

    boolean returnView(EntityWormhole mouth, PortalView frustum) {
        if (world != mouth.worldObj) return false;
        visible.clear();
        tiles.clear();
        int cx = mouth.exitX() >> 4, cz = mouth.exitZ() >> 4;
        for (Section s : cache.values()) {
            WorldRenderer wr = s.renderer;
            if (s.savedUntil < world.getTotalWorldTime() || Math.abs((wr.posX >> 4)-cx) > 1
                    || Math.abs((wr.posZ >> 4)-cz) > 1 || wr.rendererBoundingBox == null) continue;
            if (frustum.isBoundingBoxInFrustum(wr.rendererBoundingBox)) visible.add(wr);
        }
        // Never replay tile entities from an unloaded chunk.
        return !visible.isEmpty();
    }

    private Section section(Chunk chunk, int x, int y, int z, boolean warm) {
        ChunkCoordinates key = new ChunkCoordinates(x,y,z);
        Section s = cache.get(key);
        if (s != null && s.chunk != chunk) {
            s.release();
            cache.remove(key);
            s = null;
        }
        boolean budget = builds < 8 && (!warm || warmBuilds < 2);
        if (s == null) {
            if (!budget || !makeRoom(buildTick)) return null;
            s = new Section(world, chunk, x,y,z);
            cache.put(key,s);
        }
        s.used = buildTick;
        if (s.renderer.needsUpdate && budget) {
            builds++;
            if (warm) warmBuilds++;
            s.renderer.updateRenderer(Minecraft.getMinecraft().renderViewEntity);
        }
        return s;
    }

    int prepare(EntityWormhole mouth, WorldRenderer[] grid, PortalView frustum, int rings) {
        if (world != mouth.worldObj) {
            release();
            world = mouth.worldObj;
            world.addWorldAccess(this);
        }
        long tick = world.getTotalWorldTime();
        if (tick != buildTick) {
            warmed.clear();
            builds = warmBuilds = 0;
            buildTick = tick;
            Iterator<Section> it = cache.values().iterator();
            while (it.hasNext()) {
                Section s = it.next();
                if (tick - s.used > 80 || (!s.chunk.isChunkLoaded && s.savedUntil < tick)) {
                    s.release();
                    it.remove();
                }
            }
        }
        visible.clear();
        tiles.clear();
        Arrays.fill(covered, 0);
        int cx = mouth.exitX() >> 4, cz = mouth.exitZ() >> 4;
        for (WorldRenderer wr : grid) {
            if (wr == null || wr.rendererBoundingBox == null) continue;
            int dx = (wr.posX >> 4) - cx, dz = (wr.posZ >> 4) - cz;
            int ring = Math.max(Math.abs(dx), Math.abs(dz));
            // Ignore isolated vanilla geometry beyond a gap in the stream.
            if (ring > rings) continue;
            boolean local = ring <= RANGE;
            if (wr.skipRenderPass[0] && wr.skipRenderPass[1]) {
                if (wr.tileEntityRenderers.isEmpty() && (wr.needsUpdate || !wr.skipAllRenderPasses())) continue;
            } else if (frustum.isBoundingBoxInFrustum(wr.rendererBoundingBox)) {
                visible.add(wr);
            }
            // Include non-ticking special renderers, even in sections with no ordinary faces.
            if (!wr.tileEntityRenderers.isEmpty()) tiles.addAll(wr.tileEntityRenderers);
            if (local) covered[(dx+RANGE)*WIDTH + dz+RANGE] |= 1 << (wr.posY >> 4);
        }
        // Only compile sections that aren't already represented by a vanilla list.
        for (int r = 0; r <= Math.min(RANGE, rings); r++) {
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                int mask = covered[(dx+RANGE)*WIDTH + dz+RANGE];
                if (mask == 65535) continue;
                Chunk chunk = world.getChunkFromChunkCoords(cx+dx,cz+dz);
                ExtendedBlockStorage[] levels = chunk.getBlockStorageArray();
                int x = (cx+dx) << 4, z = (cz+dz) << 4;
                for (int i = 0; i < levels.length; i++) {
                    if ((mask & (1 << i)) != 0 || levels[i] == null || levels[i].isEmpty()) continue;
                    int y = i << 4;
                    // Warm the whole central 3x3, including the area behind
                    // the viewer. Turning around must not invalidate a live view.
                    boolean inView = frustum.isBoundingBoxInFrustum(AxisAlignedBB.getBoundingBox(x,y,z,x+16,y+16,z+16));
                    if (!inView && r > 1) continue;
                    Section s = section(chunk,x,y,z,false);
                    if (s == null) {
                        if (inView) return r-1;
                        continue;
                    }
                    if (!inView) continue;
                    visible.add(s.renderer);
                    if (!s.renderer.tileEntityRenderers.isEmpty()) tiles.addAll(s.renderer.tileEntityRenderers);
                }
            }
        }
        return rings;
    }

    // Only the extra display lists need invalidation. The main grid maintains its own.
    public void markBlockRangeForRenderUpdate(int x, int y, int z, int ex, int ey, int ez) {
        if (cache.isEmpty()) return;
        for (Section s : cache.values()) {
            WorldRenderer r = s.renderer;
            if (r.needsUpdate || r.posX > ex+1 || r.posY > ey+1 || r.posZ > ez+1
                    || r.posX+16 < x || r.posY+16 < y || r.posZ+16 < z) continue;
            r.markDirty();
        }
    }
    public void markBlockForUpdate(int x,int y,int z) { markBlockRangeForRenderUpdate(x,y,z,x,y,z); }
    public void markBlockForRenderUpdate(int x,int y,int z) { markBlockForUpdate(x,y,z); }
    public void playSound(String key,double x,double y,double z,float v,float p) { }
    public void playSoundToNearExcept(EntityPlayer e,String key,double x,double y,double z,float v,float p) { }
    public void spawnParticle(String key,double x,double y,double z,double a,double b,double c) { }
    public void onEntityCreate(Entity e) { }
    public void onEntityDestroy(Entity e) { }
    public void playRecord(String key,int x,int y,int z) { }
    public void broadcastSound(int id,int x,int y,int z,int data) { }
    public void playAuxSFX(EntityPlayer e,int id,int x,int y,int z,int data) { }
    public void destroyBlockPartially(int id,int x,int y,int z,int stage) { }
    public void onStaticEntitiesChanged() { }
}
