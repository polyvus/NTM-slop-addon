package com.example.ntmaddon.integration;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import io.netty.buffer.ByteBuf;

public class DudRepairMessage implements IMessage {
    private int dimension;
    private int x;
    private int y;
    private int z;
    private boolean repaired;
    private int facing;

    public DudRepairMessage() { }

    public DudRepairMessage(int dimension, int x, int y, int z, boolean repaired, int facing) {
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.repaired = repaired;
        this.facing = facing;
    }

    @Override
    public void fromBytes(ByteBuf buffer) {
        dimension = buffer.readInt();
        x = buffer.readInt();
        y = buffer.readInt();
        z = buffer.readInt();
        repaired = buffer.readBoolean();
        facing = buffer.readInt();
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        buffer.writeInt(dimension);
        buffer.writeInt(x);
        buffer.writeInt(y);
        buffer.writeInt(z);
        buffer.writeBoolean(repaired);
        buffer.writeInt(facing);
    }

    public void applyClientState() {
        DudRepairState.setClientFlag(dimension, x, y, z, repaired, facing);
    }
}
