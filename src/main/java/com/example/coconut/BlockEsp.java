package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Boxes around blocks you pick in the "Block ESP" tab.
 *
 * How it works: each loaded chunk is scanned once, the result is cached, and chunks are re-scanned
 * a few at a time (nearest first) so it never stalls a frame. Cached hits are re-checked against the
 * world every few ticks, so removed blocks disappear instead of leaving ghost boxes.
 *
 * Limit: it only reads block data the server has already sent to your client. If a server hides
 * blocks from your client, they are simply not there to find.
 */
public class BlockEsp extends Feature {
    private final Setting chunks = num("Chunks", 4, 1, 12, 1);
    private final Setting rescan = num("Rescan Interval (s)", 5, 1, 60, 1);
    private final Setting perTick = num("Chunks Per Tick", 2, 1, 8, 1);
    private final Setting maxBoxes = num("Max Boxes", 300, 20, 1500, 20);
    private final Setting maxDist = num("Max Distance", 96, 16, 256, 8);
    private final Setting fill = num("Fill", 0.2, 0.0, 0.6, 0.05);
    private final Setting outlineA = num("Outline Opacity", 0.95, 0.1, 1.0, 0.05);
    private final Setting outline = bool("Outline", true);
    private final Setting thick = num("Outline Thickness", 1.0, 1.0, 4.0, 0.5);
    private final Setting distLabels = bool("Distance Labels", false);
    private final Setting nameLabels = bool("Block Name Labels", false);
    private final Setting labelSize = num("Label Size", 1.0, 0.6, 2.0, 0.1);
    private final Setting tracers = bool("Tracers", false);
    private final Setting fade = bool("Fade With Distance", true);
    private final Setting colour = mode("Colour", 0, "Per Block", "Custom");
    private final Setting cr = num("Custom R", 80, 0, 255, 5);
    private final Setting cg = num("Custom G", 220, 0, 255, 5);
    private final Setting cb = num("Custom B", 255, 0, 255, 5);
    private final Setting exposed = bool("Only Exposed To Air", false);
    private final Setting minY = num("Min Y", -64, -64, 320, 4);
    private final Setting maxY = num("Max Y", 320, -64, 320, 4);

    private record Hit(BlockPos pos, Block block) {
    }

    private static boolean dirty = true;
    private static final Set<Block> SET = new HashSet<>();
    private static final Map<String, float[]> PALETTE = new HashMap<>();

    static {
        pal("coal_ore", 0.35f, 0.35f, 0.38f);
        pal("iron_ore", 0.85f, 0.7f, 0.55f);
        pal("copper_ore", 0.95f, 0.5f, 0.25f);
        pal("gold_ore", 1.0f, 0.85f, 0.2f);
        pal("redstone_ore", 1.0f, 0.2f, 0.2f);
        pal("lapis_ore", 0.2f, 0.35f, 1.0f);
        pal("diamond_ore", 0.3f, 0.95f, 1.0f);
        pal("emerald_ore", 0.2f, 1.0f, 0.4f);
        pal("nether_quartz_ore", 0.95f, 0.95f, 0.95f);
        pal("nether_gold_ore", 1.0f, 0.8f, 0.2f);
        pal("ancient_debris", 0.7f, 0.4f, 0.25f);
        pal("spawner", 0.7f, 0.3f, 1.0f);
        pal("beacon", 0.4f, 1.0f, 0.9f);
        pal("chest", 1.0f, 0.67f, 0.0f);
        pal("ender_chest", 0.67f, 0.25f, 1.0f);
    }

    private static void pal(String name, float r, float g, float b) {
        PALETTE.put(name, new float[]{r, g, b});
        PALETTE.put("deepslate_" + name, new float[]{r, g, b});
    }

    private final Map<Long, List<Hit>> cache = new HashMap<>();
    private final Map<Long, Integer> scannedAt = new HashMap<>();
    private final List<Hit> visible = new ArrayList<>();
    private int tick;
    private int lastSig = Integer.MIN_VALUE;

    public BlockEsp() {
        super("BlockESP", Category.RENDER, "Boxes around any blocks you choose in the Block ESP tab.");
    }

    /** Call after the block list changes. */
    static void refresh() {
        dirty = true;
    }

    private static void rebuild() {
        SET.clear();
        Set<String> ids = new HashSet<>(CoconutClient.CONFIG.blockEsp);
        for (Block b : BuiltInRegistries.BLOCK) {
            if (ids.contains(BuiltInRegistries.BLOCK.getKey(b).toString())) SET.add(b);
        }
        dirty = false;
    }

    private float[] colorFor(Block b) {
        if (colour.asInt() == 1) return new float[]{cr.asInt() / 255f, cg.asInt() / 255f, cb.asInt() / 255f};
        int rgb = rgbFor(b);
        return new float[]{((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f};
    }

    /** The colour a block gets in "Per Block" mode: your own choice, else the built-in palette, else a stable hash colour. */
    static int rgbFor(Block b) {
        String id = BuiltInRegistries.BLOCK.getKey(b).toString();
        Integer own = CoconutClient.CONFIG.blockEspColors.get(id);
        if (own != null) return own & 0xFFFFFF;
        String path = BuiltInRegistries.BLOCK.getKey(b).getPath();
        float[] known = PALETTE.get(path);
        if (known != null) return ((int) (known[0] * 255) << 16) | ((int) (known[1] * 255) << 8) | (int) (known[2] * 255);
        float hue = (Math.abs(path.hashCode()) % 360) / 360f;
        return Mth.hsvToRgb(hue, 0.7f, 1f) & 0xFFFFFF;
    }

    @Override
    public void onDisable() {
        cache.clear();
        scannedAt.clear();
        visible.clear();
    }

    @Override
    public void onTick(Minecraft c) {
        LocalPlayer p = c.player;
        tick++;
        int sig = minY.asInt() * 1000 + maxY.asInt();
        if (dirty || sig != lastSig) {
            if (dirty) rebuild();
            lastSig = sig;
            cache.clear();
            scannedAt.clear();
        }
        if (SET.isEmpty()) {
            visible.clear();
            return;
        }

        int pcx = p.blockPosition().getX() >> 4;
        int pcz = p.blockPosition().getZ() >> 4;
        int r = chunks.asInt();

        // forget chunks that are out of range or unloaded
        cache.keySet().removeIf(k -> {
            int cx = (int) (k >> 32);
            int cz = (int) (long) k;
            return Math.abs(cx - pcx) > r || Math.abs(cz - pcz) > r;
        });
        scannedAt.keySet().removeIf(k -> !cache.containsKey(k));

        // scan the nearest due chunks, a few per tick
        int rescanTicks = rescan.asInt() * 20;
        List<long[]> due = new ArrayList<>();
        for (int cx = pcx - r; cx <= pcx + r; cx++) {
            for (int cz = pcz - r; cz <= pcz + r; cz++) {
                long key = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
                Integer at = scannedAt.get(key);
                if (at == null || tick - at >= rescanTicks) {
                    long d = (long) (cx - pcx) * (cx - pcx) + (long) (cz - pcz) * (cz - pcz);
                    due.add(new long[]{d, cx, cz, key});
                }
            }
        }
        due.sort(Comparator.comparingLong(a -> a[0]));
        int budget = perTick.asInt();
        int lo = minY.asInt();
        int hi = maxY.asInt();
        for (long[] d : due) {
            if (budget <= 0) break;
            int cx = (int) d[1];
            int cz = (int) d[2];
            long key = d[3];
            LevelChunk chunk = c.level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) {
                cache.remove(key);
                scannedAt.remove(key);
                continue;
            }
            List<Hit> list = new ArrayList<>();
            Scan.chunk(chunk, cx, cz, lo, hi, st -> SET.contains(st.getBlock()), (pos, st) -> {
                if (list.size() < 512) list.add(new Hit(pos, st.getBlock()));
            });
            cache.put(key, list);
            scannedAt.put(key, tick);
            budget--;
        }

        if (tick % 5 == 0) rebuildVisible(c, p);
    }

    private void rebuildVisible(Minecraft c, LocalPlayer p) {
        double md = maxDist.value;
        double mdSq = md * md;
        boolean ex = exposed.on();
        List<Hit> out = new ArrayList<>();
        for (List<Hit> list : cache.values()) {
            for (int i = list.size() - 1; i >= 0; i--) {
                Hit h = list.get(i);
                if (c.level.getBlockState(h.pos()).getBlock() != h.block()) {
                    list.remove(i); // block is gone: no ghost boxes
                    continue;
                }
                if (p.distanceToSqr(h.pos().getX() + 0.5, h.pos().getY() + 0.5, h.pos().getZ() + 0.5) > mdSq) continue;
                if (ex) {
                    boolean open = false;
                    for (Direction d : Direction.values()) {
                        if (c.level.getBlockState(h.pos().relative(d)).isAir()) {
                            open = true;
                            break;
                        }
                    }
                    if (!open) continue;
                }
                out.add(h);
            }
        }
        out.sort(Comparator.comparingDouble(h -> p.distanceToSqr(h.pos().getX() + 0.5, h.pos().getY() + 0.5, h.pos().getZ() + 0.5)));
        int cap = maxBoxes.asInt();
        visible.clear();
        for (int i = 0; i < out.size() && i < cap; i++) visible.add(out.get(i));
    }

    @Override
    public void onRender(Minecraft c) {
        LocalPlayer p = c.player;
        Vec3 from = p.getEyePosition().add(p.getLookAngle().scale(0.6));
        double md = maxDist.value;
        for (Hit h : visible) {
            float[] col = colorFor(h.block());
            float k = 1f;
            if (fade.on()) {
                double d = Math.sqrt(p.distanceToSqr(h.pos().getX() + 0.5, h.pos().getY() + 0.5, h.pos().getZ() + 0.5));
                k = (float) Math.max(0.35, 1.0 - 0.65 * (d / md));
            }
            AABB bb = new AABB(h.pos()).inflate(0.002);
            if (fill.value > 0) Draw.box(bb, col, (float) fill.value * k);
            if (outline.on()) Draw.outline(bb, col, (float) outlineA.value * k, (float) thick.value);
            if (tracers.on()) Draw.line(from, bb.getCenter(), col[0], col[1], col[2], 0.7f * k);
        }
    }

    @Override
    public void onHud(net.minecraft.client.gui.GuiGraphics g, Minecraft c) {
        if (!distLabels.on() && !nameLabels.on()) return;
        LocalPlayer p = c.player;
        int n = 0;
        for (Hit h : visible) {
            if (n++ >= 20) break;
            Vec3 at = new Vec3(h.pos().getX() + 0.5, h.pos().getY() + 1.2, h.pos().getZ() + 0.5);
            StringBuilder sb = new StringBuilder();
            if (nameLabels.on()) sb.append(h.block().getName().getString());
            if (distLabels.on()) {
                if (sb.length() > 0) sb.append("  ");
                sb.append((int) Math.sqrt(p.distanceToSqr(at.x, at.y, at.z))).append("m");
            }
            float[] col = colorFor(h.block());
            int argb = 0xFF000000 | ((int) (col[0] * 255) << 16) | ((int) (col[1] * 255) << 8) | (int) (col[2] * 255);
            Proj.label(g, c, at, sb.toString(), argb, (float) labelSize.value);
        }
    }
}
