package com.example.coconut;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

final class Gfx {
    private Gfx() {
    }

    /** Filled circle drawn as horizontal bands. Big circles use thicker bands so they cost few draw calls. */
    static void circle(GuiGraphics g, int cx, int cy, int r, int argb) {
        int step = Math.max(1, r / 40);
        for (int dy = -r; dy <= r; dy += step) {
            int mid = Math.min(r, dy + step / 2);
            int half = (int) Math.sqrt((double) r * r - (double) mid * mid);
            g.fill(cx - half, cy + dy, cx + half + 1, Math.min(cy + r + 1, cy + dy + step), argb);
        }
    }

    /** Filled rounded rectangle (whole-unit steps). Rows with the same inset are merged into one draw call. */
    static void rrect(GuiGraphics g, int x1, int y1, int x2, int y2, int r, int argb) {
        int w = x2 - x1;
        int h = y2 - y1;
        if (w <= 0 || h <= 0) return;
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        if (r == 0) {
            g.fill(x1, y1, x2, y2, argb);
            return;
        }
        g.fill(x1, y1 + r, x2, y2 - r, argb);
        int i = 0;
        while (i < r) {
            int dx = insetOf(r, i);
            int j = i + 1;
            while (j < r && insetOf(r, j) == dx) j++;
            g.fill(x1 + dx, y1 + i, x2 - dx, y1 + j, argb);
            g.fill(x1 + dx, y2 - j, x2 - dx, y2 - i, argb);
            i = j;
        }
    }

    private static int insetOf(int r, int row) {
        double d = r - row - 0.5;
        return r - (int) Math.round(Math.sqrt((double) r * r - d * d));
    }

    static void rrectAA(GuiGraphics g, float fx1, float fy1, float fx2, float fy2, float fr, int argb, int s) {
        rrectAA(g, fx1, fy1, fx2, fy2, fr, argb, s, true);
    }

    /**
     * Rounded rectangle drawn at 1/s unit steps. Rows with identical edges are merged, and small shapes skip the
     * soft edge pixels, so a button costs about a dozen draw calls instead of hundreds.
     */
    static void rrectAA(GuiGraphics g, float fx1, float fy1, float fx2, float fy2, float fr, int argb, int s, boolean aa) {
        int a = (argb >>> 24) & 255;
        if (a == 0) return;
        if (s <= 1 && !aa) {
            rrect(g, Math.round(fx1), Math.round(fy1), Math.round(fx2), Math.round(fy2), Math.round(fr), argb);
            return;
        }
        int x1 = Math.round(fx1 * s);
        int y1 = Math.round(fy1 * s);
        int x2 = Math.round(fx2 * s);
        int y2 = Math.round(fy2 * s);
        int w = x2 - x1;
        int h = y2 - y1;
        if (w <= 0 || h <= 0) return;
        int R = Math.max(0, Math.min(Math.round(fr * s), Math.min(w, h) / 2));
        boolean edges = aa && R > 10;
        int rgb = argb & 0xFFFFFF;
        var ps = g.pose();
        ps.pushMatrix();
        ps.scale(1f / s, 1f / s);
        if (R == 0) {
            g.fill(x1, y1, x2, y2, argb);
        } else {
            g.fill(x1, y1 + R, x2, y2 - R, argb);
            int i = 0;
            while (i < R) {
                double inset = insetExact(R, i);
                int k = edges ? (int) Math.floor(inset) : (int) Math.round(inset);
                int ea = edges ? (int) (a * (1 - (inset - k))) : 0;
                int j = i + 1;
                while (j < R) {
                    double in2 = insetExact(R, j);
                    int k2 = edges ? (int) Math.floor(in2) : (int) Math.round(in2);
                    int ea2 = edges ? (int) (a * (1 - (in2 - k2))) : 0;
                    if (k2 != k || Math.abs(ea2 - ea) > 24) break;
                    j++;
                }
                int sx1 = x1 + k + (edges ? 1 : 0);
                int sx2 = x2 - k - (edges ? 1 : 0);
                if (sx2 > sx1) {
                    g.fill(sx1, y1 + i, sx2, y1 + j, argb);
                    g.fill(sx1, y2 - j, sx2, y2 - i, argb);
                }
                if (edges && ea > 0) {
                    int edge = (ea << 24) | rgb;
                    g.fill(x1 + k, y1 + i, x1 + k + 1, y1 + j, edge);
                    g.fill(x2 - k - 1, y1 + i, x2 - k, y1 + j, edge);
                    g.fill(x1 + k, y2 - j, x1 + k + 1, y2 - i, edge);
                    g.fill(x2 - k - 1, y2 - j, x2 - k, y2 - i, edge);
                }
                i = j;
            }
        }
        ps.popMatrix();
    }

    private static double insetExact(int R, int row) {
        double dy = R - row - 0.5;
        return R - Math.sqrt(Math.max(0, (double) R * R - dy * dy));
    }

    static int alpha(int color, int a) {
        return ((Math.max(0, Math.min(255, a)) & 0xFF) << 24) | (color & 0xFFFFFF);
    }

    static int lerp(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int aa = (int) Mth.lerp(t, (a >>> 24) & 0xFF, (b >>> 24) & 0xFF);
        int r = (int) Mth.lerp(t, (a >> 16) & 0xFF, (b >> 16) & 0xFF);
        int g = (int) Mth.lerp(t, (a >> 8) & 0xFF, (b >> 8) & 0xFF);
        int bl = (int) Mth.lerp(t, a & 0xFF, b & 0xFF);
        return (aa << 24) | (r << 16) | (g << 8) | bl;
    }

    static int rainbow(float offset) {
        float hue = ((System.currentTimeMillis() % 4000L) / 4000f + offset) % 1f;
        return 0xFF000000 | Mth.hsvToRgb(hue, 0.6f, 1f);
    }
}
