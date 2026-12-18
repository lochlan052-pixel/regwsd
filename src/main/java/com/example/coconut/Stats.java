package com.example.coconut;

import java.util.Map;

/** Local usage counters. Nothing leaves your computer. */
final class Stats {
    private static Map<String, Double> data;
    static long sessionTicks;

    private Stats() {
    }

    static void init(ModConfig cfg) {
        data = cfg.stats;
        add("sessions", 1);
    }

    static double get(String key) {
        return data == null ? 0 : data.getOrDefault(key, 0.0);
    }

    static Map<String, Double> all() {
        return data;
    }

    static void add(String key, double v) {
        if (data != null) data.merge(key, v, Double::sum);
    }

    static void tick() {
        if (data == null) return;
        sessionTicks++;
        add("playTicks", 1);
        for (Feature f : Features.ALL) {
            if (f.isEnabled()) add("usage." + f.id, 1);
        }
    }

    static void toggled(Feature f) {
        if (Notifications.ready) add("toggles." + f.id, 1);
    }

    static void clearUsage() {
        if (data == null) return;
        data.keySet().removeIf(k -> k.startsWith("usage.") || k.startsWith("toggles."));
    }

    static String time(double ticks) {
        long s = (long) (ticks / 20);
        long h = s / 3600;
        long m = (s % 3600) / 60;
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m " + (s % 60) + "s";
        return s + "s";
    }
}
