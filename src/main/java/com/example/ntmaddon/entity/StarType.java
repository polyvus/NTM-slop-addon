package com.example.ntmaddon.entity;

/** Ordinals are the item, save and shader IDs. */
public enum StarType {
    RED_DWARF("red_dwarf", 4),
    WHITE_DWARF("white_dwarf", 6),
    BROWN_DWARF("brown_dwarf", 3),
    NEUTRON_STAR("neutron_star", 2);

    private static final StarType[] TYPES = values();
    public final String key;
    public final int diameter;

    StarType(String key, int diameter) {
        this.key = key;
        this.diameter = diameter;
    }

    public float radius() { return diameter * 0.5F; }

    public static StarType fromId(int id) {
        return id >= 0 && id < TYPES.length ? TYPES[id] : RED_DWARF;
    }
}
