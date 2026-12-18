package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

/** One toggleable module. */
public abstract class Feature {

    public enum Category {
        COMBAT("Combat", 0xFFFF4D6D),
        MOVEMENT("Movement", 0xFF4DA3FF),
        PLAYER("Player", 0xFFFF9F43),
        RENDER("Render", 0xFFB26BFF),
        WORLD("World", 0xFF3DDC97),
        UTILITY("Utility", 0xFF3CC8C8),
        HUD("HUD", 0xFF6CB6FF),
        MISC("Misc", 0xFFFFC857);

        public final String label;
        public final int color;

        Category(String label, int color) {
            this.label = label;
            this.color = color;
        }
    }

    public static class Setting {
        public final String name;
        public double value;
        public final double min, max, step, def;
        public final boolean bool;
        public final String[] options;
        /** Shown only when Expert Mode is on. */
        public boolean advanced;
        /** Optional section name; the menu shows each section as a drop-down. */
        public String group;
        /** Smoothed value for animations. */
        public double shown;

        Setting(String name, double def, double min, double max, double step, boolean bool, String[] options) {
            this.name = name;
            this.value = def;
            this.shown = def;
            this.def = def;
            this.min = min;
            this.max = max;
            this.step = step;
            this.bool = bool;
            this.options = options;
        }

        public boolean on() {
            return value >= 0.5;
        }

        public int asInt() {
            return (int) Math.round(value);
        }

        public boolean is(String option) {
            return options != null && options[Math.max(0, Math.min(options.length - 1, asInt()))].equalsIgnoreCase(option);
        }

        public void set(double v) {
            double snapped = Math.round((v - min) / step) * step + min;
            value = Math.round(Math.max(min, Math.min(max, snapped)) * 1000.0) / 1000.0;
        }

        public void raise() {
            if (options != null) value = (asInt() + 1) % options.length;
            else if (bool) value = on() ? 0 : 1;
            else set(value + step);
        }

        public void lower() {
            if (options != null) value = (asInt() - 1 + options.length) % options.length;
            else if (bool) value = on() ? 0 : 1;
            else set(value - step);
        }

        public String display() {
            if (options != null) return options[Math.max(0, Math.min(options.length - 1, asInt()))];
            if (bool) return on() ? "ON" : "OFF";
            if (step >= 1) return String.valueOf(asInt());
            return String.format("%.2f", value);
        }
    }

    public final String id;
    public final String name;
    public final String description;
    public final Category category;
    public final List<Setting> settings = new ArrayList<>();

    // GUI state
    public boolean expanded;
    public float anim;
    public float glow;
    public float hover;

    private boolean enabled;

    protected Feature(String name, Category category, String description) {
        this.name = name;
        this.id = name.toLowerCase().replace(" ", "_");
        this.category = category;
        this.description = description;
        Setting n = bool("Notify on Toggle", true);
        n.advanced = true;
        Setting l = bool("Show in HUD List", true);
        l.advanced = true;
        Setting a = bool("Auto Disable on Leave", false);
        a.advanced = true;
    }

    protected Setting num(String name, double def, double min, double max, double step) {
        Setting s = new Setting(name, def, min, max, step, false, null);
        settings.add(s);
        return s;
    }

    protected Setting bool(String name, boolean def) {
        Setting s = new Setting(name, def ? 1 : 0, 0, 1, 1, true, null);
        settings.add(s);
        return s;
    }

    protected Setting mode(String name, int def, String... options) {
        Setting s = new Setting(name, def, 0, options.length - 1, 1, false, options);
        settings.add(s);
        return s;
    }

    /** Puts the named settings into one drop-down section in the menu. */
    protected void groupOf(String group, String... names) {
        for (String n : names) s(n).group = group;
    }

    public Setting s(String settingName) {
        for (Setting s : settings) {
            if (s.name.equalsIgnoreCase(settingName)) return s;
        }
        throw new IllegalArgumentException("No setting '" + settingName + "' on " + name);
    }

    /** HUD widgets return {width, height} (and have X / Y settings) so the HUD editor can drag them. */
    public int[] hudBox() {
        return null;
    }

    public void resetSettings() {
        for (Setting s : settings) s.value = s.def;
    }

    public boolean defaultEnabled() {
        return false;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean value) {
        boolean was = enabled;
        enabled = value;
        if (was != value) {
            Notifications.toggled(this, value);
            Stats.toggled(this);
            if (value) Features.markRecent(this);
        }
        if (was && !value) {
            try {
                onDisable();
            } catch (Exception ignored) {
            }
        }
    }

    public void toggle() {
        setEnabled(!enabled);
    }

    /** Runs every client tick while the module is on and a world is loaded. */
    public abstract void onTick(Minecraft client);

    /** Runs at the very start of each client tick (before input is processed). */
    public void onPreTick(Minecraft client) {
    }

    /** Called every frame while on, to draw boxes/lines in the world (see Draw). */
    public void onRender(Minecraft client) {
    }

    /** Called every frame while on, to draw on the screen (see Hud). */
    public void onHud(GuiGraphics g, Minecraft client) {
    }

    public void onDisable() {
    }
}
