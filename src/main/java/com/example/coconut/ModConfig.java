package com.example.coconut;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Saved to .minecraft/config/coconut.json. */
public class ModConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("coconut.json");

    /** Which modules are on (key = module id). */
    public Map<String, Boolean> modules = new LinkedHashMap<>();
    /** Module settings (key = "moduleId.Setting Name"). */
    public Map<String, Double> settings = new LinkedHashMap<>();
    /** Player names that combat modules never target. */
    public List<String> friends = new ArrayList<>();
    /** Saved waypoints. */
    public List<Waypoint> waypoints = new ArrayList<>();
    /** Text or /commands sent by the four Macro keys. */
    public List<String> macros = new ArrayList<>(List.of("", "", "", ""));

    /** Module ids the user starred. */
    public List<String> favorites = new ArrayList<>();
    /** Blocks the Block ESP draws (registry ids like minecraft:diamond_ore). */
    public List<String> blockEsp = new ArrayList<>(List.of("minecraft:diamond_ore", "minecraft:deepslate_diamond_ore", "minecraft:ancient_debris"));
    /** Per-block Block ESP colours (registry id to 0xRRGGBB). Blocks without an entry use the automatic palette. */
    public Map<String, Integer> blockEspColors = new LinkedHashMap<>();
    /** Most recently switched-on modules, newest first. */
    public List<String> recent = new ArrayList<>();
    /** ClickGUI window positions (key = window name, value = {x, y}). */
    public Map<String, int[]> windows = new LinkedHashMap<>();
    /** Usage counters (usage.<id> = ticks enabled, toggles.<id>, playTicks, sessions). */
    public Map<String, Double> stats = new LinkedHashMap<>();

    public static class Waypoint {
        public String name;
        public String dimension;
        public int x, y, z;

        public Waypoint(String name, String dimension, int x, int y, int z) {
            this.name = name;
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private void fix() {
        if (modules == null) modules = new LinkedHashMap<>();
        if (settings == null) settings = new LinkedHashMap<>();
        if (friends == null) friends = new ArrayList<>();
        if (waypoints == null) waypoints = new ArrayList<>();
        if (macros == null) macros = new ArrayList<>();
        if (favorites == null) favorites = new ArrayList<>();
        if (blockEsp == null) blockEsp = new ArrayList<>();
        if (recent == null) recent = new ArrayList<>();
        if (windows == null) windows = new LinkedHashMap<>();
        if (stats == null) stats = new LinkedHashMap<>();
        while (macros.size() < 4) macros.add("");
    }

    static ModConfig read(Path path) {
        if (Files.exists(path)) {
            try {
                ModConfig cfg = GSON.fromJson(Files.readString(path), ModConfig.class);
                if (cfg != null) {
                    cfg.fix();
                    return cfg;
                }
            } catch (Exception e) {
                System.err.println("[coconut] Could not read " + path + ": " + e);
            }
        }
        return null;
    }

    public static ModConfig load() {
        ModConfig cfg = read(FILE);
        return cfg != null ? cfg : new ModConfig();
    }

    public void save() {
        try {
            Files.writeString(FILE, GSON.toJson(this));
        } catch (IOException e) {
            System.err.println("[coconut] Could not save config: " + e);
        }
    }
}
