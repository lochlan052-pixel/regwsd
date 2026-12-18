package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Saved coordinates. Press B to save your position; the nearest one shows above your hotbar. */
public class Waypoints extends Feature {

    public Waypoints() {
        super("Waypoints", Category.UTILITY, "Shows the nearest saved waypoint. Press B to save your spot.");
    }

    @Override
    public boolean defaultEnabled() {
        return true;
    }

    public static void addHere(Minecraft c) {
        LocalPlayer p = c.player;
        String dim = c.level.dimension().toString();
        int n = CoconutClient.CONFIG.waypoints.size() + 1;
        ModConfig.Waypoint w = new ModConfig.Waypoint("WP" + n, dim,
                (int) Math.floor(p.getX()), (int) Math.floor(p.getY()), (int) Math.floor(p.getZ()));
        CoconutClient.CONFIG.waypoints.add(w);
        CoconutClient.CONFIG.save();
        p.displayClientMessage(Component.literal(
                "Saved " + w.name + " at " + w.x + ", " + w.y + ", " + w.z + " (rename it in config/coconut.json)"), false);
    }

    private static String direction(float rel) {
        if (rel > -22.5f && rel <= 22.5f) return "ahead";
        if (rel > 22.5f && rel <= 67.5f) return "ahead-right";
        if (rel > 67.5f && rel <= 112.5f) return "right";
        if (rel > 112.5f && rel <= 157.5f) return "behind-right";
        if (rel > 157.5f || rel <= -157.5f) return "behind";
        if (rel > -157.5f && rel <= -112.5f) return "behind-left";
        if (rel > -112.5f && rel <= -67.5f) return "left";
        return "ahead-left";
    }

    @Override
    public void onRender(Minecraft c) {
        String dim = c.level.dimension().toString();
        for (ModConfig.Waypoint w : CoconutClient.CONFIG.waypoints) {
            if (!dim.equals(w.dimension)) continue;
            Draw.box(w.x + 0.35, w.y, w.z + 0.35, w.x + 0.65, w.y + 256, w.z + 0.65, 1.0f, 0.85f, 0.2f, 0.35f);
            Draw.outline(w.x, w.y, w.z, w.x + 1, w.y + 1, w.z + 1, 1.0f, 0.85f, 0.2f, 1.0f);
        }
    }

    @Override
    public void onTick(Minecraft c) {
        LocalPlayer p = c.player;
        if (p.tickCount % 10 != 0) return;
        String dim = c.level.dimension().toString();

        ModConfig.Waypoint best = null;
        double bestDist = Double.MAX_VALUE;
        for (ModConfig.Waypoint w : CoconutClient.CONFIG.waypoints) {
            if (!dim.equals(w.dimension)) continue;
            double dx = w.x + 0.5 - p.getX();
            double dz = w.z + 0.5 - p.getZ();
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d < bestDist) {
                bestDist = d;
                best = w;
            }
        }
        if (best == null) return;

        double dx = best.x + 0.5 - p.getX();
        double dz = best.z + 0.5 - p.getZ();
        float bearing = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float rel = Mth.wrapDegrees(bearing - p.getYRot());
        p.displayClientMessage(Component.literal(
                best.name + ": " + Math.round(bestDist) + "m " + direction(rel)
                        + "  (" + best.x + ", " + best.y + ", " + best.z + ")"), true);
    }
}
