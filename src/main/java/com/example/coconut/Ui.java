package com.example.coconut;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

import java.util.EnumMap;
import java.util.Map;

/** Smooth UI text (the bundled Inter font) and a few drawing helpers. */
final class Ui {
    enum F {
        REG("ui"), BOLD("ui_bold"), SMALL("ui_small"), H2("ui_h2"), TITLE("ui_title");

        final String id;

        F(String id) {
            this.id = id;
        }
    }

    private static final Map<F, FontDescription> FONTS = new EnumMap<>(F.class);

    private Ui() {
    }

    private static FontDescription desc(F f) {
        return FONTS.computeIfAbsent(f, k -> new FontDescription.Resource(Identifier.fromNamespaceAndPath("coconut", k.id)));
    }

    /** null = not tested yet. If the bundled font fails to load, every glyph is the same box, so widths match. */
    private static Boolean fontWorks;

    static boolean smooth() {
        if (Theme.num("Custom Font (Inter)", 0) < 0.5) return false;
        if (fontWorks == null) {
            try {
                Font font = net.minecraft.client.Minecraft.getInstance().font;
                FontDescription d = desc(F.REG);
                int wi = font.width(Component.literal("i").withStyle(st -> st.withFont(d)));
                int ww = font.width(Component.literal("W").withStyle(st -> st.withFont(d)));
                fontWorks = wi != ww;
            } catch (Throwable t) {
                fontWorks = false;
            }
        }
        return fontWorks;
    }

    /** Set by the menu each frame: true = skip glows and shadows (slow computers). */
    static boolean low;

    private static final Map<String, Component> COMPS = new java.util.HashMap<>();
    private static final Map<String, Integer> WIDTHS = new java.util.HashMap<>();
    private static boolean lastSmooth;

    static Component comp(String s, F f) {
        boolean sm = smooth();
        if (sm != lastSmooth || COMPS.size() > 4000) {
            COMPS.clear();
            WIDTHS.clear();
            lastSmooth = sm;
        }
        String key = f.ordinal() + s;
        Component c = COMPS.get(key);
        if (c == null) {
            if (!sm) c = Component.literal(s);
            else {
                FontDescription d = desc(f);
                c = Component.literal(s).withStyle(st -> st.withFont(d));
            }
            COMPS.put(key, c);
        }
        return c;
    }

    static int w(Font font, String s, F f) {
        Component c = comp(s, f);
        String key = f.ordinal() + s;
        Integer cached = WIDTHS.get(key);
        if (cached != null) return cached;
        int wd = font.width(c);
        WIDTHS.put(key, wd);
        return wd;
    }

    static void text(GuiGraphics g, Font font, String s, int x, int y, int color, F f) {
        g.drawString(font, comp(s, f), x, y, color, false);
    }

    /** Soft drop shadow under a rounded box. */
    static void shadow(GuiGraphics g, int x1, int y1, int x2, int y2, int r, int color, int spread) {
        if (low) return;
        int base = (color >>> 24) & 255;
        int step = Math.max(1, spread / 3);
        for (int i = spread; i >= 1; i -= step) {
            int a = (int) (base * (1.0 - (double) i / (spread + 1)) * 0.35 * Math.min(2.5, step));
            Gfx.rrect(g, x1 - i, y1 - i + 3, x2 + i, y2 + i + 3, r + i, Gfx.alpha(color, a));
        }
    }

    /** Coloured glow around a rounded box. */
    static void glow(GuiGraphics g, int x1, int y1, int x2, int y2, int r, int color, int spread, float strength) {
        if (low || strength < 0.05f) return;
        int step = Math.max(1, spread / 3);
        for (int i = spread; i >= 1; i -= step) {
            int a = (int) (110 * strength * (1.0 - (double) i / (spread + 1)) * 0.5);
            Gfx.rrect(g, x1 - i, y1 - i, x2 + i, y2 + i, r + i, Gfx.alpha(color, a));
        }
    }
}
