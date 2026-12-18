package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** World-to-screen projection for text labels (distance, names, scores). Uses the camera entity so it also works in Freecam. */
final class Proj {
    private Proj() {
    }

    /** Returns {screenX, screenY, depth} in GUI-scaled pixels, or null if the point is behind the camera. */
    static float[] toScreen(Minecraft c, Vec3 p) {
        Entity e = c.getCameraEntity();
        if (e == null) return null;
        Vec3 cam = Draw.camera();
        float pt = c.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float yaw = e.getViewYRot(pt);
        float pitch = e.getViewXRot(pt);
        Vec3 f = Vec3.directionFromRotation(pitch, yaw);
        Vec3 r = Vec3.directionFromRotation(0f, yaw + 90f);
        Vec3 u = r.cross(f);
        Vec3 d = p.subtract(cam);
        double z = d.dot(f);
        if (z < 0.1) return null;
        double x = d.dot(r);
        double y = d.dot(u);
        int w = c.getWindow().getGuiScaledWidth();
        int h = c.getWindow().getGuiScaledHeight();
        double tanHalf = Math.tan(Math.toRadians(c.options.fov().get()) / 2.0);
        double aspect = w / (double) h;
        float sx = (float) (w / 2.0 + (x / (z * tanHalf * aspect)) * (w / 2.0));
        float sy = (float) (h / 2.0 - (y / (z * tanHalf)) * (h / 2.0));
        if (sx < -50 || sx > w + 50 || sy < -50 || sy > h + 50) return null;
        return new float[]{sx, sy, (float) z};
    }

    /** Draws centered text at a world position. */
    static void label(GuiGraphics g, Minecraft c, Vec3 at, String text, int color, float scale) {
        float[] s = toScreen(c, at);
        if (s == null) return;
        int w = c.font.width(text);
        var ps = g.pose();
        ps.pushMatrix();
        ps.translate(s[0], s[1]);
        ps.scale(scale, scale);
        g.fill(-w / 2 - 2, -2, w / 2 + 3, 10, 0x80000000);
        g.drawString(c.font, text, -w / 2, 0, color, true);
        ps.popMatrix();
    }
}
