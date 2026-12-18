package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ore X-Ray. Highlights ores through solid terrain with bright boxes, labels and tracers.
 * It does not make the terrain itself see-through (that needs a world-rendering patch, which this client does not have).
 * Chunks are scanned a few at a time and cached, so long ranges do not cause lag spikes.
 * Only reads block data the server has sent to your client.
 */
public class XRay extends Feature {
    private static final String[] NAMES = {"Diamond", "Emerald", "Gold", "Iron", "Redstone", "Lapis", "Copper", "Coal",
            "Ancient Debris", "Nether Quartz", "Nether Gold", "Spawner"};
    private static final float[][] COLORS = {
            {0.30f, 0.95f, 1.00f}, {0.20f, 1.00f, 0.40f}, {1.00f, 0.85f, 0.20f}, {0.95f, 0.75f, 0.60f},
            {1.00f, 0.20f, 0.20f}, {0.25f, 0.40f, 1.00f}, {1.00f, 0.50f, 0.25f}, {0.45f, 0.45f, 0.50f},
            {0.80f, 0.45f, 0.25f}, {0.95f, 0.95f, 0.90f}, {1.00f, 0.95f, 0.40f}, {0.70f, 0.20f, 1.00f}};

    private final Setting chunks = num("Range (chunks)", 5, 1, 12, 1);
    private final Setting perTick = num("Chunks Per Tick", 2, 1, 8, 1);
    private final Setting rescan = num("Rescan Interval (s)", 6, 1, 60, 1);
    private final Setting maxBoxes = num("Max Boxes", 400, 20, 2000, 20);
    private final Setting minY = num("Min Y", -64, -64, 320, 4);
    private final Setting maxY = num("Max Y", 320, -64, 320, 4);
    private final Setting fill = num("Fill", 0.35, 0.0, 0.8, 0.05);
    private final Setting outlineA = num("Outline Opacity", 1.0, 0.1, 1.0, 0.05);
    private final Setting thick = num("Outline Thickness", 1.5, 1.0, 4.0, 0.5);
    private final Setting fade = bool("Fade With Distance", false);
    private final Setting tracers = bool("Tracers", false);
    private final Setting nameLabels = bool("Ore Name Labels", false);
    private final Setting distLabels = bool("Distance Labels", false);
    private final Setting labelSize = num("Label Size", 1.0, 0.6, 2.0, 0.1);
    private final Setting bright = bool("Night Vision", true);
    private final Setting[] on = new Setting[NAMES.length];

    private record Ore(BlockPos pos, int kind) {
    }

    private final Map<Long, List<Ore>> cache = new HashMap<>();
    private final Map<Long, Long> scanned = new HashMap<>();
    private final List<Ore> visible = new ArrayList<>();
    private boolean gaveNv;

    public XRay() {
        super("XRay", Category.RENDER, "Shows ores through solid terrain with bright boxes, labels and tracers, plus night vision so caves are not dark. Terrain itself stays solid.");
        boolean[] def = {true, true, true, false, false, false, false, false, true, false, false, true};
        for (int i = 0; i < NAMES.length; i++) on[i] = bool(NAMES[i], def[i]);
        groupOf("Ores", NAMES);
        groupOf("Scanning", "Range (chunks)", "Chunks Per Tick", "Rescan Interval (s)", "Max Boxes", "Min Y", "Max Y");
        groupOf("Appearance", "Fill", "Outline Opacity", "Outline Thickness", "Fade With Distance", "Tracers");
        groupOf("Labels", "Ore Name Labels", "Distance Labels", "Label Size");
        groupOf("View", "Night Vision");
    }

    private int kind(BlockState s) {
        if (s.isAir()) return -1;
        int k = -1;
        if (s.is(BlockTags.DIAMOND_ORES)) k = 0;
        else if (s.is(BlockTags.EMERALD_ORES)) k = 1;
        else if (s.is(BlockTags.GOLD_ORES)) k = s.is(Blocks.NETHER_GOLD_ORE) ? 10 : 2;
        else if (s.is(BlockTags.IRON_ORES)) k = 3;
        else if (s.is(BlockTags.REDSTONE_ORES)) k = 4;
        else if (s.is(BlockTags.LAPIS_ORES)) k = 5;
        else if (s.is(BlockTags.COPPER_ORES)) k = 6;
        else if (s.is(BlockTags.COAL_ORES)) k = 7;
        else if (s.is(Blocks.ANCIENT_DEBRIS)) k = 8;
        else if (s.is(Blocks.NETHER_QUARTZ_ORE)) k = 9;
        else if (s.is(Blocks.SPAWNER)) k = 11;
        return k >= 0 && on[k].on() ? k : -1;
    }

    private boolean any(BlockState s) {
        return !s.isAir() && (s.is(BlockTags.DIAMOND_ORES) || s.is(BlockTags.EMERALD_ORES) || s.is(BlockTags.GOLD_ORES)
                || s.is(BlockTags.IRON_ORES) || s.is(BlockTags.REDSTONE_ORES) || s.is(BlockTags.LAPIS_ORES)
                || s.is(BlockTags.COPPER_ORES) || s.is(BlockTags.COAL_ORES) || s.is(Blocks.ANCIENT_DEBRIS)
                || s.is(Blocks.NETHER_QUARTZ_ORE) || s.is(Blocks.SPAWNER));
    }

    private static long key(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    @Override
    public void onDisable() {
        cache.clear();
        scanned.clear();
        visible.clear();
        Minecraft c = Minecraft.getInstance();
        if (gaveNv && c.player != null && !Features.isOn("fullbright")) c.player.removeEffect(MobEffects.NIGHT_VISION);
        gaveNv = false;
    }

    @Override
    public void onTick(Minecraft c) {
        LocalPlayer p = c.player;
        if (c.level == null) return;
        if (bright.on() && p.tickCount % 20 == 0) {
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 600, 0, false, false, false));
            gaveNv = true;
        }
        int pcx = p.blockPosition().getX() >> 4;
        int pcz = p.blockPosition().getZ() >> 4;
        int r = chunks.asInt();
        long now = System.currentTimeMillis();
        long stale = (long) (rescan.value * 1000);

        // chunks that need (re)scanning, nearest first
        List<int[]> todo = new ArrayList<>();
        for (int cx = pcx - r; cx <= pcx + r; cx++) {
            for (int cz = pcz - r; cz <= pcz + r; cz++) {
                Long t = scanned.get(key(cx, cz));
                if (t == null || now - t > stale) todo.add(new int[]{cx, cz});
            }
        }
        todo.sort(Comparator.comparingInt(a -> (a[0] - pcx) * (a[0] - pcx) + (a[1] - pcz) * (a[1] - pcz)));
        int done = 0;
        for (int[] a : todo) {
            if (done >= perTick.asInt()) break;
            LevelChunk chunk = c.level.getChunkSource().getChunkNow(a[0], a[1]);
            if (chunk == null) continue;
            List<Ore> list = new ArrayList<>();
            Scan.chunk(chunk, a[0], a[1], minY.asInt(), maxY.asInt(), this::any, (pos, st) -> {
                int k = kind(st);
                if (k >= 0) list.add(new Ore(pos, k));
            });
            cache.put(key(a[0], a[1]), list);
            scanned.put(key(a[0], a[1]), now);
            done++;
        }
        // drop chunks that are out of range
        if (p.tickCount % 40 == 0) {
            cache.keySet().removeIf(k -> {
                int cx = (int) (k >> 32);
                int cz = (int) (long) k;
                return Math.abs(cx - pcx) > r + 2 || Math.abs(cz - pcz) > r + 2;
            });
            scanned.keySet().removeIf(k -> !cache.containsKey(k));
        }
        // rebuild the visible list: still ore, nearest first, capped
        if (p.tickCount % 5 == 0) {
            List<Ore> all = new ArrayList<>();
            for (List<Ore> l : cache.values()) {
                for (Ore o : l) {
                    int k = kind(c.level.getBlockState(o.pos()));
                    if (k >= 0) all.add(new Ore(o.pos(), k));
                }
            }
            all.sort(Comparator.comparingDouble(o -> p.distanceToSqr(o.pos().getX() + 0.5, o.pos().getY() + 0.5, o.pos().getZ() + 0.5)));
            visible.clear();
            int cap = maxBoxes.asInt();
            for (int i = 0; i < all.size() && i < cap; i++) visible.add(all.get(i));
        }
    }

    @Override
    public void onRender(Minecraft c) {
        LocalPlayer p = c.player;
        if (p == null) return;
        Vec3 from = p.getEyePosition().add(p.getLookAngle().scale(0.6));
        double md = chunks.value * 16.0;
        for (Ore o : visible) {
            float[] col = COLORS[o.kind()];
            float k = 1f;
            if (fade.on()) {
                double d = Math.sqrt(p.distanceToSqr(o.pos().getX() + 0.5, o.pos().getY() + 0.5, o.pos().getZ() + 0.5));
                k = (float) Math.max(0.4, 1.0 - 0.6 * (d / md));
            }
            AABB bb = new AABB(o.pos()).inflate(0.002);
            if (fill.value > 0) Draw.box(bb, col, (float) fill.value * k);
            Draw.outline(bb, col, (float) outlineA.value * k, (float) thick.value);
            if (tracers.on()) Draw.line(from, bb.getCenter(), col[0], col[1], col[2], 0.7f * k);
        }
    }

    @Override
    public void onHud(GuiGraphics g, Minecraft c) {
        if (!nameLabels.on() && !distLabels.on()) return;
        LocalPlayer p = c.player;
        int shown = 0;
        for (Ore o : visible) {
            if (shown++ > 60) break;
            Vec3 at = Vec3.atCenterOf(o.pos()).add(0, 0.9, 0);
            String t = "";
            if (nameLabels.on()) t = NAMES[o.kind()];
            if (distLabels.on()) {
                int d = (int) Math.sqrt(p.distanceToSqr(at.x, at.y, at.z));
                t = t.isEmpty() ? d + "m" : t + " " + d + "m";
            }
            float[] col = COLORS[o.kind()];
            int rgb = 0xFF000000 | ((int) (col[0] * 255) << 16) | ((int) (col[1] * 255) << 8) | (int) (col[2] * 255);
            Proj.label(g, c, at, t, rgb, (float) labelSize.value);
        }
    }
}
