package com.example.coconut;

/** Reads the colours and shape settings from the ClickGUI module. */
final class Theme {
    private static Feature gui;

    private Theme() {
    }

    private static Feature g() {
        if (gui == null) gui = Features.get("clickgui");
        return gui;
    }

    private static final java.util.Map<String, Feature.Setting> CACHE = new java.util.HashMap<>();
    private static Feature.Setting colourMode;

    static double num(String name, double fallback) {
        Feature f = g();
        if (f == null) return fallback;
        Feature.Setting s = CACHE.get(name);
        if (s == null) {
            s = f.s(name);
            CACHE.put(name, s);
        }
        return s.value;
    }

    static int rgb(String prefix) {
        int r = (int) num(prefix + " R", 123);
        int gr = (int) num(prefix + " G", 92);
        int b = (int) num(prefix + " B", 255);
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }

    static int accent1() {
        return rgb("Accent");
    }

    static int accent2() {
        return rgb("Accent 2");
    }

    /** off = position along a list or gradient, 0..1. */
    static int accent(float off) {
        Feature f = g();
        if (f == null) return 0xFF7B5CFF;
        int a = accent1();
        int b = accent2();
        double t = System.currentTimeMillis() / 1000.0;
        if (colourMode == null) colourMode = f.s("Colour Mode");
        return switch (colourMode.asInt()) {
            case 1 -> Gfx.lerp(a, b, Math.max(0f, Math.min(1f, off)));
            case 2 -> Gfx.rainbow(off * 0.5f);
            case 3 -> Gfx.lerp(a, b, (float) (0.5 + 0.5 * Math.sin(t * 1.5 + off * 3.0)));
            default -> a;
        };
    }

    static int accent() {
        return accent(0f);
    }

    static int radius() {
        return (int) num("Corner Radius", 5);
    }
}
