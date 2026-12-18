package com.example.coconut;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Features {
    public static final List<Feature> ALL = new ArrayList<>();
    private static final Map<String, Feature> MAP = new HashMap<>();

    private Features() {
    }

    private static void add(Feature f) {
        ALL.add(f);
        MAP.put(f.id, f);
    }

    public static boolean isOn(String id) {
        Feature x = get(id);
        return x != null && x.isEnabled();
    }

    public static Feature get(String id) {
        return MAP.get(id);
    }

    public static void init(ModConfig cfg) {
        // Combat
        add(new CombatFeatures.KillAura());
        add(new CombatFeatures.TriggerBot());
        add(new CombatFeatures.AimAssist());
        add(new CombatExtras.AutoClicker());
        add(new CombatExtras.Reach());
        add(new CombatExtras.Velocity());
        add(new CombatExtras.Criticals());
        add(new CombatExtras.HitBoxes());
        add(new CombatExtras.AutoWeapon());
        add(new CombatExtras.WTap());
        add(new CombatFeatures.AutoTotem());
        add(new CrystalAura());
        add(new PvpExtras.AutoPot());
        add(new PvpExtras.AutoGap());
        add(new PvpExtras.AutoShield());
        add(new PvpExtras.BowAim());
        add(new PvpExtras.TargetStrafe());
        add(new PvpExtras.EscapePearl());
        add(new PvpExtras.MaceKill());
        add(new PvpExtras.Surround());
        add(new PvpExtras.AutoWeb());
        add(new PvpExtras.AutoRefill());
        add(new PvpExtras.PvpAlerts());
        add(new PvpVisuals.DamageIndicators());
        add(new PvpVisuals.TargetESP());
        add(new PvpVisuals.MiddleClickFriend());
        // Movement
        add(new MovementFeatures.Sprint());
        add(new MovementFeatures.Speed());
        add(new MovementFeatures.Flight());
        add(new MovementFeatures.Step());
        add(new MovementExtras.NoSlow());
        add(new MovementExtras.HighJump());
        add(new MovementExtras.LongJump());
        add(new MovementExtras.SafeWalk());
        add(new MovementFeatures.Spider());
        add(new MovementExtras.Jesus());
        add(new MovementFeatures.DoubleJump());
        add(new MovementFeatures.AutoWalk());
        add(new MovementExtras.AutoTravel());
        // Player
        add(new PlayerExtras.AutoTool());
        add(new PlayerExtras.AutoArmor());
        add(new PlayerExtras.InventoryManager());
        add(new WorldFeatures.ChestStealer());
        add(new PlayerExtras.FastPlace());
        add(new PlayerExtras.FastUse());
        add(new MovementFeatures.NoFall());
        add(new PlayerExtras.AntiAFK());
        add(new PlayerExtras.AutoEat());
        add(new MiscFeatures.AutoRespawn());
        // Visual
        add(new RenderFeatures.PlayerESP());
        add(new RenderFeatures.MobESP());
        add(new VisualExtras.ItemESP());
        add(new RenderFeatures.StorageESP());
        add(new BlockEsp());
        add(new RenderFeatures.Tracers());
        add(new RenderFeatures.Nametags());
        add(new RenderFeatures.Fullbright());
        add(new XRay());
        add(new RenderFeatures.Chams());
        add(new Freecam());
        add(new WorldExtras.BlockOverlay());
        add(new VisualExtras.HudFeature());
        add(new VisualExtras.Keystrokes());
        add(new VisualExtras.Radar());
        // World
        add(new WorldExtras.Scaffold());
        add(new WorldExtras.FastBreak());
        add(new WorldFeatures.Nuker());
        add(new WorldExtras.AutoMine());
        add(new WorldExtras.AutoFarm());
        add(new WorldFeatures.StorageScan());
        add(new WorldExtras.StashFinder());
        add(new ChunkFinder());
        add(new WorldFeatures.NewChunks());
        add(new WorldFeatures.PortalFinder());
        // Misc
        // Utility
        add(new MiscExtras.Macros());
        add(new Waypoints());
        add(new MiscFeatures.EntityRadar());
        add(new MiscFeatures.CoordLogger());
        add(new MiscExtras.Performance());
        // HUD
        add(new HudExtras.TargetHud());
        add(new HudExtras.ArmorStatus());
        add(new HudExtras.CombatHud());
        add(new HudExtras.PotionEffects());
        add(new HudExtras.SessionInfo());
        add(new HudExtras.PerfMonitor());
        // Misc
        add(new MiscExtras.ClickGui());

        apply(cfg);
    }

    public static boolean isFav(Feature f) {
        return CoconutClient.CONFIG.favorites.contains(f.id);
    }

    public static void toggleFav(Feature f) {
        List<String> fav = CoconutClient.CONFIG.favorites;
        if (!fav.remove(f.id)) fav.add(f.id);
    }

    public static void markRecent(Feature f) {
        if (!Notifications.ready) return;
        List<String> r = CoconutClient.CONFIG.recent;
        r.remove(f.id);
        r.add(0, f.id);
        while (r.size() > 8) r.remove(r.size() - 1);
    }

    /** Whole setup as one line of text you can paste to a friend. */
    public static String exportCode() {
        save();
        try {
            return Base64.getEncoder().encodeToString(Files.readAllBytes(ModConfig.FILE));
        } catch (IOException e) {
            return "";
        }
    }

    public static boolean importCode(String code) {
        try {
            Path tmp = FabricLoader.getInstance().getConfigDir().resolve("coconut-import.json");
            Files.write(tmp, Base64.getDecoder().decode(code.trim()));
            ModConfig p = ModConfig.read(tmp);
            Files.deleteIfExists(tmp);
            if (p == null) return false;
            ModConfig cur = CoconutClient.CONFIG;
            cur.modules = p.modules;
            cur.settings = p.settings;
            cur.friends = p.friends;
            cur.waypoints = p.waypoints;
            cur.macros = p.macros;
            cur.blockEsp = p.blockEsp;
            apply(cur);
            save();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean profileExists(int n) {
        return Files.exists(profilePath(n));
    }

    static void apply(ModConfig cfg) {
        boolean ready = Notifications.ready;
        Notifications.ready = false;
        for (Feature f : ALL) {
            f.setEnabled(cfg.modules.getOrDefault(f.id, f.defaultEnabled()));
            for (Feature.Setting s : f.settings) {
                Double v = cfg.settings.get(f.id + "." + s.name);
                if (v != null) s.value = v;
            }
        }
        Notifications.ready = ready;
    }

    public static List<Feature> in(Feature.Category category) {
        List<Feature> out = new ArrayList<>();
        for (Feature f : ALL) {
            if (f.category == category) out.add(f);
        }
        return out;
    }

    public static void save() {
        ModConfig cfg = CoconutClient.CONFIG;
        for (Feature f : ALL) {
            cfg.modules.put(f.id, f.isEnabled());
            for (Feature.Setting s : f.settings) {
                cfg.settings.put(f.id + "." + s.name, s.value);
            }
        }
        cfg.save();
    }

    private static Path profilePath(int n) {
        return FabricLoader.getInstance().getConfigDir().resolve("coconut-profile-" + n + ".json");
    }

    public static boolean saveProfile(int n) {
        save();
        try {
            Files.copy(ModConfig.FILE, profilePath(n), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public static boolean loadProfile(int n) {
        ModConfig p = ModConfig.read(profilePath(n));
        if (p == null) return false;
        ModConfig cur = CoconutClient.CONFIG;
        cur.modules = p.modules;
        cur.settings = p.settings;
        cur.friends = p.friends;
        cur.waypoints = p.waypoints;
        cur.macros = p.macros;
        apply(cur);
        save();
        return true;
    }
}
