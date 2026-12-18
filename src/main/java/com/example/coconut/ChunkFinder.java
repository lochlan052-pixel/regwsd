package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Chunk Finder.
 *
 * MODE 1, "Base Evidence Score": adds up evidence for player activity in each chunk and gives it a 0-100 EVIDENCE SCORE.
 * This is NOT a probability. Nothing here is calibrated against real data, so a score of 80 does not mean "80% chance of a
 * base". It is a ranking: higher means more of the things players build and fewer natural explanations.
 *
 * Evidence (each can be switched off, each has a weight and a cap so one thing cannot dominate):
 *   Shulker boxes 6 each (cap 24), Beacons 15 each (cap 30), Ender chests 4 each (cap 12) - these basically never generate
 *   naturally. Containers 2 each (cap 20), Automation (hoppers, droppers, dispensers, observers, pistons, repeaters,
 *   comparators, furnaces) 1.5 each (cap 15) - these also appear in villages, mineshafts and other structures, so they are
 *   weaker. Built blocks (concrete, stained glass; ignored under 10) 0.08 each (cap 12), lighting 0.2 (cap 5),
 *   farmland and crops 0.15 (cap 6), obsidian 0.25 (cap 6) are weak hints. The sum is multiplied by Detection Sensitivity.
 *
 * Limits: it only reads chunks your client has loaded. Unloaded chunks are never scanned or guessed. Villages, strongholds,
 * mineshafts and trial chambers can raise a score. A server that hides or fakes blocks can hide a base entirely. Every
 * number shown comes straight from blocks in the loaded data; the score itself is the heuristic.
 *
 * MODE 2, "Single Block Count": simply counts one kind of block per chunk (confirmed counts, no scoring).
 */
public class ChunkFinder extends Feature {
    private static final String[] TARGETS = {"Spawners", "Beacons", "Obsidian", "Diamond Ore", "Ancient Debris",
            "Emerald Ore", "Gold Ore", "Block ESP List"};
    private static final String[] EVIDENCE = {"Containers", "Shulker Boxes", "Ender Chests", "Beacons", "Automation",
            "Built Blocks", "Lighting", "Farms", "Obsidian"};
    private static final double[] WEIGHT = {2, 6, 4, 15, 1.5, 0.08, 0.2, 0.15, 0.25};
    private static final double[] CAP = {20, 24, 12, 30, 15, 12, 5, 6, 6};
    private static final int[] DEF_FROM = {0, 21, 41, 61, 81, 91, 96, 100};
    private static final int[][] DEF_COL = {{0, 120, 40}, {120, 230, 90}, {255, 225, 60}, {255, 150, 40}, {255, 50, 50},
            {255, 60, 200}, {255, 255, 255}, {255, 255, 255}};
    private static final int NOTABLE = 5; // evidence kinds below this index get sample boxes and set the Y range

    private static final Map<Block, Integer> CLASS = new IdentityHashMap<>();

    private static void buildClasses() {
        if (!CLASS.isEmpty()) return;
        for (Block b : BuiltInRegistries.BLOCK) {
            String p = BuiltInRegistries.BLOCK.getKey(b).getPath();
            int k = -1;
            if (p.equals("chest") || p.equals("trapped_chest") || p.equals("barrel")) k = 0;
            else if (p.endsWith("shulker_box")) k = 1;
            else if (p.equals("ender_chest")) k = 2;
            else if (p.equals("beacon")) k = 3;
            else if (p.equals("hopper") || p.equals("dropper") || p.equals("dispenser") || p.equals("observer")
                    || p.equals("piston") || p.equals("sticky_piston") || p.equals("repeater") || p.equals("comparator")
                    || p.equals("furnace") || p.equals("blast_furnace") || p.equals("smoker")) k = 4;
            else if (p.endsWith("_concrete") || p.equals("glass") || p.endsWith("_stained_glass")) k = 5;
            else if (p.equals("torch") || p.equals("wall_torch") || p.equals("soul_torch") || p.equals("soul_wall_torch")
                    || p.equals("lantern") || p.equals("soul_lantern") || p.equals("glowstone") || p.equals("sea_lantern")
                    || p.equals("shroomlight")) k = 6;
            else if (p.equals("farmland") || p.equals("wheat") || p.equals("carrots") || p.equals("potatoes") || p.equals("beetroots")) k = 7;
            else if (p.equals("obsidian") || p.equals("crying_obsidian")) k = 8;
            if (k >= 0) CLASS.put(b, k);
        }
    }

    private final Setting mode = mode("Mode", 0, "Base Evidence Score", "Single Block Count");
    private final Setting target = mode("Single Block Target", 0, TARGETS);
    private final Setting chunks = num("Chunks", 8, 2, 16, 1);
    private final Setting maxRender = num("Max Render Distance", 256, 32, 512, 16);
    private final Setting minShow = num("Min Score To Show", 8, 1, 100, 1);
    private final Setting sensitivity = num("Detection Sensitivity", 1.0, 0.5, 2.0, 0.1);
    private final Setting minCount = num("Min Count Per Chunk", 3, 1, 200, 1);
    private final Setting perTick = num("Chunks Per Tick", 2, 1, 8, 1);
    private final Setting rescan = num("Rescan Interval (s)", 30, 5, 300, 5);
    private final Setting minY = num("Min Y", -64, -64, 320, 4);
    private final Setting maxY = num("Max Y", 320, -64, 320, 4);
    private final Setting[] ind = new Setting[EVIDENCE.length];
    private final Setting outline = bool("Chunk Outline", true);
    private final Setting thick = num("Outline Thickness", 2.0, 1.0, 5.0, 0.5);
    private final Setting fill = bool("Fill Chunk", false);
    private final Setting fillA = num("Fill Opacity", 0.12, 0.02, 0.6, 0.02);
    private final Setting column = mode("Column Height", 0, "Evidence Range", "Around Player");
    private final Setting beam = bool("Beam", true);
    private final Setting boxes = bool("Highlight Found Blocks", true);
    private final Setting labels = bool("Show Labels", true);
    private final Setting labelSize = num("Label Size", 1.0, 0.6, 2.0, 0.1);
    private final Setting labelCol = mode("Label Colour", 0, "Band Colour", "White", "Custom");
    private final Setting lr = num("Label R", 255, 0, 255, 5);
    private final Setting lg = num("Label G", 255, 0, 255, 5);
    private final Setting lb = num("Label B", 255, 0, 255, 5);
    private final Setting panel = bool("Status Panel", true);
    private final Setting panelX = num("Panel X", 6, 0, 1200, 2);
    private final Setting panelY = num("Panel Y", 60, 0, 700, 2);
    private final Setting alert = mode("Alert", 0, "Chat and Toast", "Toast Only", "Off");
    private final Setting alertMin = num("Alert Min Score", 40, 1, 100, 1);
    private final Setting autoWp = bool("Auto Waypoint", false);
    private final Setting bandCount = num("Band Count", 5, 2, 8, 1);
    private final Setting[] bandFrom = new Setting[8];
    private final Setting[][] bandCol = new Setting[8][3];

    private static final class Result {
        int cx, cz, count, score, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        final int[] counts = new int[EVIDENCE.length];
        final List<BlockPos> sample = new ArrayList<>();
        int scannedTick;
    }

    private final Map<Long, Result> results = new HashMap<>();
    private final Set<Long> alerted = new HashSet<>();
    private final List<Result> flagged = new ArrayList<>();
    private Set<Block> custom = new HashSet<>();
    private int lastSig = Integer.MIN_VALUE;
    private int tick;
    private int loadedInRange;
    private int scannedInRange;
    private int wpCount;

    public ChunkFinder() {
        super("ChunkFinder", Category.WORLD,
                "Scores chunks by evidence of player activity (a ranking, not a probability). Only reads loaded chunks.");
        for (int i = 0; i < EVIDENCE.length; i++) ind[i] = bool("Indicator: " + EVIDENCE[i], true);
        for (int i = 0; i < 8; i++) {
            bandFrom[i] = num("Band " + (i + 1) + " From", DEF_FROM[i], 0, 100, 1);
            bandCol[i][0] = num("Band " + (i + 1) + " R", DEF_COL[i][0], 0, 255, 5);
            bandCol[i][1] = num("Band " + (i + 1) + " G", DEF_COL[i][1], 0, 255, 5);
            bandCol[i][2] = num("Band " + (i + 1) + " B", DEF_COL[i][2], 0, 255, 5);
            if (i >= 5) {
                bandFrom[i].advanced = true;
                for (Setting s : bandCol[i]) s.advanced = true;
            }
        }
    }

    /** Colour of the band this score falls into: the active band with the highest "From" that is not above the score. */
    private float[] bandColor(int score) {
        int best = -1;
        int bestFrom = -1;
        for (int i = 0; i < bandCount.asInt(); i++) {
            int from = bandFrom[i].asInt();
            if (from <= score && from > bestFrom) {
                bestFrom = from;
                best = i;
            }
        }
        if (best < 0) best = 0;
        return new float[]{bandCol[best][0].asInt() / 255f, bandCol[best][1].asInt() / 255f, bandCol[best][2].asInt() / 255f};
    }

    private Predicate<BlockState> singlePredicate() {
        return switch (target.asInt()) {
            case 0 -> st -> st.is(Blocks.SPAWNER);
            case 1 -> st -> st.is(Blocks.BEACON);
            case 2 -> st -> st.is(Blocks.OBSIDIAN);
            case 3 -> st -> st.is(Blocks.DIAMOND_ORE) || st.is(Blocks.DEEPSLATE_DIAMOND_ORE);
            case 4 -> st -> st.is(Blocks.ANCIENT_DEBRIS);
            case 5 -> st -> st.is(Blocks.EMERALD_ORE) || st.is(Blocks.DEEPSLATE_EMERALD_ORE);
            case 6 -> st -> st.is(Blocks.GOLD_ORE) || st.is(Blocks.DEEPSLATE_GOLD_ORE) || st.is(Blocks.NETHER_GOLD_ORE);
            default -> st -> custom.contains(st.getBlock());
        };
    }

    private void resetAll() {
        results.clear();
        alerted.clear();
        flagged.clear();
    }

    @Override
    public void onDisable() {
        resetAll();
        loadedInRange = 0;
        scannedInRange = 0;
    }

    private void rebuildCustom() {
        custom = new HashSet<>();
        Set<String> ids = new HashSet<>(CoconutClient.CONFIG.blockEsp);
        for (Block b : BuiltInRegistries.BLOCK) {
            if (ids.contains(BuiltInRegistries.BLOCK.getKey(b).toString())) custom.add(b);
        }
    }

    private Result scan(LevelChunk chunk, int cx, int cz, int lo, int hi) {
        Result r = new Result();
        r.cx = cx;
        r.cz = cz;
        r.scannedTick = tick;
        if (mode.asInt() == 1) {
            Scan.chunk(chunk, cx, cz, lo, hi, singlePredicate(), (pos, st) -> note(r, pos, true));
            r.count = Arrays.sum(r.counts);
            int need = Math.max(1, minCount.asInt());
            r.score = Math.min(100, r.count * 100 / (need * 4));
            return r;
        }
        boolean[] on = new boolean[EVIDENCE.length];
        for (int i = 0; i < on.length; i++) on[i] = ind[i].on();
        Scan.chunk(chunk, cx, cz, lo, hi, st -> CLASS.containsKey(st.getBlock()), (pos, st) -> {
            int k = CLASS.get(st.getBlock());
            if (!on[k]) return;
            if (k == 0 && st.getBlock() instanceof ChestBlock && st.hasProperty(ChestBlock.TYPE)
                    && st.getValue(ChestBlock.TYPE) == ChestType.RIGHT) return; // count a double chest once
            r.counts[k]++;
            r.count++;
            if (k < NOTABLE) note(r, pos, false);
        });
        double sum = 0;
        for (int k = 0; k < EVIDENCE.length; k++) {
            int n = r.counts[k];
            if (k == 5 && n < 10) n = 0;
            sum += Math.min(CAP[k], WEIGHT[k] * n);
        }
        r.score = (int) Math.round(Math.max(0, Math.min(100, sum * sensitivity.value)));
        return r;
    }

    private static void note(Result r, BlockPos pos, boolean single) {
        if (single) {
            r.counts[0]++;
        }
        r.lo = Math.min(r.lo, pos.getY());
        r.hi = Math.max(r.hi, pos.getY());
        if (r.sample.size() < 64) r.sample.add(pos);
    }

    private static final class Arrays {
        static int sum(int[] a) {
            int s = 0;
            for (int v : a) s += v;
            return s;
        }
    }

    private boolean isFlagged(Result r) {
        return mode.asInt() == 1 ? r.count >= minCount.asInt() : r.score >= minShow.asInt();
    }

    @Override
    public void onTick(Minecraft c) {
        LocalPlayer p = c.player;
        tick++;
        buildClasses();
        int indSig = 0;
        for (int i = 0; i < ind.length; i++) if (ind[i].on()) indSig |= 1 << i;
        int sig = Objects.hash(mode.asInt(), target.asInt(), minY.asInt(), maxY.asInt(), indSig, (int) (sensitivity.value * 10),
                mode.asInt() == 1 && target.asInt() == 7 ? CoconutClient.CONFIG.blockEsp.hashCode() : 0,
                mode.asInt() == 1 ? minCount.asInt() : 0);
        if (sig != lastSig) {
            lastSig = sig;
            resetAll();
            if (mode.asInt() == 1 && target.asInt() == 7) rebuildCustom();
        }

        int pcx = p.blockPosition().getX() >> 4;
        int pcz = p.blockPosition().getZ() >> 4;
        int r = chunks.asInt();
        results.keySet().removeIf(k -> Math.abs((int) (k >> 32) - pcx) > r || Math.abs((int) (long) k - pcz) > r);
        alerted.removeIf(k -> !results.containsKey(k));

        int rescanTicks = rescan.asInt() * 20;
        List<long[]> due = new ArrayList<>();
        int loaded = 0;
        int scanned = 0;
        for (int cx = pcx - r; cx <= pcx + r; cx++) {
            for (int cz = pcz - r; cz <= pcz + r; cz++) {
                long key = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
                if (c.level.getChunkSource().getChunkNow(cx, cz) == null) {
                    results.remove(key); // unloaded: never keep stale results
                    continue;
                }
                loaded++;
                Result old = results.get(key);
                if (old == null || tick - old.scannedTick >= rescanTicks) {
                    due.add(new long[]{(long) (cx - pcx) * (cx - pcx) + (long) (cz - pcz) * (cz - pcz), cx, cz, key});
                }
                if (old != null) scanned++;
            }
        }
        loadedInRange = loaded;
        due.sort(Comparator.comparingLong(a -> a[0]));
        int budget = perTick.asInt();
        int lo = minY.asInt();
        int hi = maxY.asInt();
        for (long[] d : due) {
            if (budget-- <= 0) break;
            LevelChunk chunk = c.level.getChunkSource().getChunkNow((int) d[1], (int) d[2]);
            if (chunk == null) continue;
            if (!results.containsKey(d[3])) scanned++;
            results.put(d[3], scan(chunk, (int) d[1], (int) d[2], lo, hi));
        }
        scannedInRange = scanned;

        if (tick % 5 != 0) return;
        double maxD = maxRender.value;
        flagged.clear();
        for (Map.Entry<Long, Result> en : results.entrySet()) {
            Result res = en.getValue();
            if (!isFlagged(res)) continue;
            if (Math.hypot(res.cx * 16 + 8 - p.getX(), res.cz * 16 + 8 - p.getZ()) > maxD) continue;
            flagged.add(res);
            if (alerted.add(en.getKey()) && (mode.asInt() == 1 || res.score >= alertMin.asInt())) announce(c, res);
        }
        flagged.sort(Comparator.comparingDouble(res -> p.distanceToSqr(res.cx * 16 + 8, p.getY(), res.cz * 16 + 8)));
        while (flagged.size() > 40) flagged.remove(flagged.size() - 1);
    }

    private String evidenceText(Result res) {
        if (mode.asInt() == 1) return res.count + " " + TARGETS[target.asInt()].toLowerCase();
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < EVIDENCE.length; k++) {
            if (res.counts[k] > 0) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(res.counts[k]).append(' ').append(EVIDENCE[k].toLowerCase());
            }
        }
        return sb.toString();
    }

    private void announce(Minecraft c, Result res) {
        int x = res.cx * 16 + 8;
        int z = res.cz * 16 + 8;
        String head = mode.asInt() == 1 ? "" : "evidence score " + res.score + " (a ranking, not a probability): ";
        String what = head + evidenceText(res) + " in chunk " + res.cx + ", " + res.cz + " (around " + x + ", " + z + ")";
        if (alert.asInt() == 0 && c.player != null) c.player.displayClientMessage(Component.literal("[Coconut] ChunkFinder: " + what), false);
        if (alert.asInt() != 2) Notifications.push("ChunkFinder", what, 0xFF5CE1E6);
        if (autoWp.on()) {
            int y = res.lo == Integer.MAX_VALUE ? (int) c.player.getY() : res.lo;
            CoconutClient.CONFIG.waypoints.add(new ModConfig.Waypoint("Chunk " + (++wpCount), c.level.dimension().toString(), x, y, z));
        }
    }

    @Override
    public void onRender(Minecraft c) {
        LocalPlayer p = c.player;
        for (Result res : flagged) {
            float[] col = bandColor(res.score);
            double x0 = res.cx * 16.0;
            double z0 = res.cz * 16.0;
            double y0;
            double y1;
            if (column.asInt() == 1 || res.lo == Integer.MAX_VALUE) {
                y0 = p.getY() - 24;
                y1 = p.getY() + 40;
            } else {
                y0 = res.lo - 1.0;
                y1 = res.hi + 2.0;
            }
            if (fill.on()) Draw.box(x0, y0, z0, x0 + 16, y1, z0 + 16, col[0], col[1], col[2], (float) fillA.value);
            if (outline.on()) Draw.outline(x0, y0, z0, x0 + 16, y1, z0 + 16, col[0], col[1], col[2], 0.95f, (float) thick.value);
            if (beam.on()) Draw.line(new Vec3(x0 + 8, y0, z0 + 8), new Vec3(x0 + 8, y1 + 60, z0 + 8), col[0], col[1], col[2], 0.8f, (float) thick.value);
            if (boxes.on()) {
                for (BlockPos pos : res.sample) {
                    AABB bb = new AABB(pos).inflate(0.002);
                    Draw.box(bb, col, 0.2f);
                    Draw.outline(bb, col, 0.9f);
                }
            }
        }
    }

    @Override
    public void onHud(GuiGraphics g, Minecraft c) {
        if (c.player == null) return;
        if (labels.on()) {
            int n = 0;
            for (Result res : flagged) {
                if (n++ >= 14) break;
                int color;
                if (labelCol.asInt() == 0) {
                    float[] b = bandColor(res.score);
                    color = 0xFF000000 | ((int) (b[0] * 255) << 16) | ((int) (b[1] * 255) << 8) | (int) (b[2] * 255);
                } else if (labelCol.asInt() == 2) {
                    color = 0xFF000000 | (lr.asInt() << 16) | (lg.asInt() << 8) | lb.asInt();
                } else {
                    color = 0xFFFFFFFF;
                }
                double y = res.lo == Integer.MAX_VALUE ? c.player.getY() : (res.lo + res.hi) / 2.0;
                String text = mode.asInt() == 1 ? res.count + " blocks" : "Score " + res.score;
                Proj.label(g, c, new Vec3(res.cx * 16 + 8, y + 1, res.cz * 16 + 8), text, color, (float) labelSize.value);
            }
        }
        if (!panel.on()) return;
        int x = panelX.asInt();
        int y = panelY.asInt();
        List<String> lines = new ArrayList<>();
        lines.add("ChunkFinder: " + (mode.asInt() == 1 ? "count " + TARGETS[target.asInt()] : "evidence score"));
        lines.add("Scanned " + scannedInRange + " of " + loadedInRange + " loaded chunks");
        lines.add(flagged.isEmpty() ? "Nothing flagged yet" : flagged.size() + " chunk(s) flagged:");
        for (int i = 0; i < Math.min(4, flagged.size()); i++) {
            Result r = flagged.get(i);
            int dist = (int) Math.sqrt(c.player.distanceToSqr(r.cx * 16 + 8, c.player.getY(), r.cz * 16 + 8));
            String sc = mode.asInt() == 1 ? r.count + "x" : "score " + r.score;
            lines.add("  " + sc + " at " + (r.cx * 16 + 8) + ", " + (r.cz * 16 + 8) + " (" + dist + "m)");
            if (i == 0 && mode.asInt() == 0) lines.add("    " + evidenceText(r));
        }
        lines.add(mode.asInt() == 1 ? "Counts are confirmed blocks in loaded chunks" : "Score = evidence ranking, NOT a probability");
        lines.add("Unloaded chunks are never scanned");
        int w = 0;
        for (String s : lines) w = Math.max(w, c.font.width(s));
        g.fill(x - 4, y - 4, x + w + 6, y + lines.size() * 11 + 2, 0xB0080A18);
        for (int i = 0; i < lines.size(); i++) {
            int col = i == 0 ? 0xFF5CE1E6 : (i >= lines.size() - 2 ? 0xFF7C84B0 : 0xFFE4E6F5);
            g.drawString(c.font, lines.get(i), x, y + i * 11, col);
        }
    }
}
