package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

/** Toast popups plus a history list shown in the ClickGUI. */
final class Notifications {
    record Note(String title, String msg, int color, long time) {
    }

    static final List<Note> HISTORY = new ArrayList<>();
    private static final List<Note> TOASTS = new ArrayList<>();
    static boolean ready;

    private Notifications() {
    }

    static void push(String title, String msg, int color) {
        Note n = new Note(title, msg, color, System.currentTimeMillis());
        HISTORY.add(0, n);
        while (HISTORY.size() > 200) HISTORY.remove(HISTORY.size() - 1);
        TOASTS.add(n);
        while (TOASTS.size() > 6) TOASTS.remove(0);
    }

    static void toggled(Feature f, boolean on) {
        if (!ready || !f.s("Notify on Toggle").on()) return;
        Feature gui = Features.get("clickgui");
        if (gui != null && !gui.s("Toggle Alerts").on()) return;
        push(f.name, on ? "Enabled" : "Disabled", on ? 0xFF3DDC97 : 0xFFFF6B81);
    }

    static void render(GuiGraphics g, Minecraft c) {
        int pos = (int) Theme.num("Toast Position", 0);
        if (pos == 2 || TOASTS.isEmpty()) return;
        long now = System.currentTimeMillis();
        long life = (long) (Theme.num("Notification Time", 3) * 1000);
        TOASTS.removeIf(n -> now - n.time() > life);
        int w = c.getWindow().getGuiScaledWidth();
        int h = c.getWindow().getGuiScaledHeight();
        int y = pos == 0 ? 6 : h - 36;
        int step = pos == 0 ? 30 : -30;
        for (Note n : TOASTS) {
            long age = now - n.time();
            double in = Math.min(1.0, age / 220.0);
            double ease = 1 - (1 - in) * (1 - in);
            double out = Math.min(1.0, (life - age) / 300.0);
            int bw = Math.max(c.font.width(n.title()), c.font.width(n.msg())) + 22;
            int x = (int) (w - bw - 6 + (1 - ease) * (bw + 10));
            int fade = (int) (230 * Math.max(0, out));
            Gfx.rrect(g, x, y, x + bw, y + 26, 5, Gfx.alpha(0xFF0A0C1E, fade));
            Gfx.rrect(g, x, y, x + 3, y + 26, 2, Gfx.alpha(n.color(), fade));
            g.drawString(c.font, n.title(), x + 9, y + 4, Gfx.alpha(0xFFFFFFFF, Math.max(20, fade)));
            g.drawString(c.font, n.msg(), x + 9, y + 15, Gfx.alpha(0xFFB8BCD6, Math.max(20, fade)));
            y += step;
        }
    }
}
