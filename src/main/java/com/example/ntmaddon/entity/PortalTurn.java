package com.example.ntmaddon.entity;

/** Exact quarter turns keep floor-aligned exits and round trips free of drift. */
public enum PortalTurn {
    ALIGNED(1,0,0), RIGHT(0,1,90), AROUND(-1,0,180), LEFT(0,-1,-90);

    private static final PortalTurn[] TURNS = values();
    private final int cos, sin;
    public final int degrees;

    PortalTurn(int cos, int sin, int degrees) {
        this.cos = cos;
        this.sin = sin;
        this.degrees = degrees;
    }

    public static PortalTurn of(int quarters) { return TURNS[quarters & 3]; }
    public double x(double x, double z) { return cos*x - sin*z; }
    public double z(double x, double z) { return sin*x + cos*z; }
}
