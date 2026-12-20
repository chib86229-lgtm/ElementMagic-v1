package dev.elementmagic;

public enum Element {
    NONE("none", "Vô ma pháp"),
    FIRE("fire", "Hệ Lửa"),
    ICE("ice", "Hệ Băng"),
    WATER("water", "Hệ Nước"),
    TREE("tree", "Hệ Cây"),
    EARTH("earth", "Hệ Đất"),
    LIGHTNING("lightning", "Hệ Lôi");

    public final String id;
    public final String viName;

    Element(String id, String viName) {
        this.id = id;
        this.viName = viName;
    }

    /** Khắc chế (x1,5) - theo file thiết kế của từng hệ. */
    public boolean beats(Element o) {
        return switch (this) {
            case FIRE -> o == TREE || o == ICE;
            case ICE -> o == WATER || o == TREE;
            case WATER -> o == FIRE || o == EARTH;
            case TREE -> o == WATER || o == EARTH;
            case EARTH -> o == FIRE || o == LIGHTNING;
            case LIGHTNING -> o == WATER || o == TREE;
            default -> false;
        };
    }

    /** Bị khắc chế (x0,5). */
    public boolean losesTo(Element o) {
        return o.beats(this);
    }

    public float multiplier(Element target) {
        if (beats(target)) return 1.5f;
        if (losesTo(target)) return 0.5f;
        return 1.0f;
    }

    public static Element byName(String s) {
        for (Element e : values()) if (e.id.equals(s)) return e;
        return NONE;
    }
}
