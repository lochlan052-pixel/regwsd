package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class RenderFeatures {
    private RenderFeatures() {
    }

    private static final float[] RED = {1.0f, 0.25f, 0.35f};
    private static final float[] GREEN = {0.25f, 1.0f, 0.5f};
    private static final float[] ORANGE = {1.0f, 0.6f, 0.15f};

    public static class Fullbright extends Feature {
        public Fullbright() {
            super("Fullbright", Category.RENDER, "See in the dark.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p.tickCount % 20 == 0) {
                p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 600, 0, false, false, false));
            }
        }

        @Override
        public void onDisable() {
            LocalPlayer p = Minecraft.getInstance().player;
            if (p != null) p.removeEffect(MobEffects.NIGHT_VISION);
        }
    }

    public static class PlayerESP extends Feature {
        private final Setting range = num("Range", 128, 16, 512, 16);
        private final Setting fill = num("Fill", 0.2, 0.0, 0.6, 0.05);
        private final Setting outline = bool("Outline", true);

        public PlayerESP() {
            super("PlayerESP", Category.RENDER, "Boxes around other players, through walls. Friends are green.");
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onRender(Minecraft c) {
            for (AbstractClientPlayer p : c.level.players()) {
                if (p == c.player || c.player.distanceTo(p) > range.value) continue;
                float[] col = Targets.isFriend(p) ? GREEN : RED;
                AABB bb = Draw.lerped(p);
                if (fill.value > 0) Draw.box(bb, col, (float) fill.value);
                if (outline.on()) Draw.outline(bb, col, 1.0f);
            }
        }
    }

    public static class MobESP extends Feature {
        private final Setting range = num("Range", 64, 16, 256, 16);
        private final Setting fill = num("Fill", 0.15, 0.0, 0.6, 0.05);
        private final Setting hostileOnly = bool("Hostile Only", false);

        public MobESP() {
            super("MobESP", Category.RENDER, "Boxes around mobs and animals, through walls. Hostile mobs are orange.");
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onRender(Minecraft c) {
            for (Entity e : c.level.entitiesForRendering()) {
                if (!(e instanceof LivingEntity) || e instanceof Player || !e.isAlive()) continue;
                boolean hostile = e instanceof Enemy;
                if (hostileOnly.on() && !hostile) continue;
                if (c.player.distanceTo(e) > range.value) continue;
                float[] col = hostile ? ORANGE : GREEN;
                AABB bb = Draw.lerped(e);
                if (fill.value > 0) Draw.box(bb, col, (float) fill.value);
                Draw.outline(bb, col, 1.0f);
            }
        }
    }

    public static class Tracers extends Feature {
        private final Setting range = num("Range", 256, 16, 512, 16);
        private final Setting mobs = bool("Mobs", false);

        public Tracers() {
            super("Tracers", Category.RENDER, "Lines from your crosshair to other players.");
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onRender(Minecraft c) {
            LocalPlayer me = c.player;
            Vec3 start = Draw.camera().add(me.getViewVector(1.0f).scale(0.5));

            for (Entity e : c.level.entitiesForRendering()) {
                if (e == me || !(e instanceof LivingEntity) || !e.isAlive()) continue;
                boolean isPlayer = e instanceof Player;
                if (!isPlayer && !(mobs.on() && e instanceof Enemy)) continue;
                if (me.distanceTo(e) > range.value) continue;

                float[] col = isPlayer ? (Targets.isFriend(e) ? GREEN : RED) : ORANGE;
                Vec3 end = Draw.lerped(e).getCenter();
                Draw.line(start, end, col[0], col[1], col[2], 0.9f);
            }
        }
    }

    /**
     * Chest ESP. Double chests are drawn as one box, boxes match the real model size (chests are slightly
     * smaller than a full block), and the list is refreshed every few ticks so removed containers vanish
     * immediately instead of flickering or leaving ghosts. Only containers your client has been sent are shown.
     */
    public static class StorageESP extends Feature {
        private final Setting chunks = num("Chunks", 6, 1, 16, 1);
        private final Setting maxDist = num("Max Distance", 128, 16, 256, 8);
        private final Setting showChests = bool("Chests", true);
        private final Setting showTrapped = bool("Trapped Chests", true);
        private final Setting showEnder = bool("Ender Chests", true);
        private final Setting showBarrels = bool("Barrels", true);
        private final Setting showShulkers = bool("Shulker Boxes", true);
        private final Setting showSpawners = bool("Spawners", true);
        private final Setting fillA = num("Fill Opacity", 0.25, 0.0, 0.8, 0.05);
        private final Setting outlineA = num("Outline Opacity", 1.0, 0.1, 1.0, 0.05);
        private final Setting outline = bool("Outline", true);
        private final Setting thick = num("Outline Thickness", 1.0, 1.0, 4.0, 0.5);
        private final Setting tracers = bool("Tracers", false);
        private final Setting fade = bool("Fade With Distance", true);
        private final Setting distLabels = bool("Distance Labels", false);
        private final Setting nameLabels = bool("Container Names", false);
        private final Setting labelSize = num("Label Size", 1.0, 0.6, 2.0, 0.1);
        private final Setting colour = mode("Colour", 0, "By Type", "Custom");
        private final Setting cr = num("Custom R", 255, 0, 255, 5);
        private final Setting cg = num("Custom G", 170, 0, 255, 5);
        private final Setting cb = num("Custom B", 0, 0, 255, 5);
        private static final String[] TYPES = {"Chest", "Trapped Chest", "Ender Chest", "Barrel", "Shulker Box", "Spawner"};
        private static final int[][] TYPE_DEF = {{255, 170, 0}, {255, 64, 64}, {170, 64, 255}, {153, 102, 51}, {255, 120, 204}, {51, 230, 255}};
        private final Setting[][] typeCol = new Setting[TYPES.length][3];

        private record Hit(AABB box, float[] color, String name) {}

        private final List<Hit> hits = new ArrayList<>();

        public StorageESP() {
            super("ChestESP", Category.RENDER, "Boxes around chests, barrels, shulkers, ender chests and spawners.");
            for (int i = 0; i < TYPES.length; i++) {
                typeCol[i][0] = num(TYPES[i] + " R", TYPE_DEF[i][0], 0, 255, 5);
                typeCol[i][1] = num(TYPES[i] + " G", TYPE_DEF[i][1], 0, 255, 5);
                typeCol[i][2] = num(TYPES[i] + " B", TYPE_DEF[i][2], 0, 255, 5);
            }
        }

        private static int typeOf(BlockEntity be) {
            if (be instanceof TrappedChestBlockEntity) return 1;
            if (be instanceof ChestBlockEntity) return 0;
            if (be instanceof EnderChestBlockEntity) return 2;
            if (be instanceof BarrelBlockEntity) return 3;
            if (be instanceof ShulkerBoxBlockEntity) return 4;
            return 5;
        }

        private float[] colorFor(BlockEntity be) {
            if (colour.asInt() == 1) return new float[]{cr.asInt() / 255f, cg.asInt() / 255f, cb.asInt() / 255f};
            Setting[] t = typeCol[typeOf(be)];
            return new float[]{t[0].asInt() / 255f, t[1].asInt() / 255f, t[2].asInt() / 255f};
        }

        private boolean wanted(BlockEntity be) {
            if (be instanceof TrappedChestBlockEntity) return showTrapped.on();
            if (be instanceof ChestBlockEntity) return showChests.on();
            if (be instanceof EnderChestBlockEntity) return showEnder.on();
            if (be instanceof BarrelBlockEntity) return showBarrels.on();
            if (be instanceof ShulkerBoxBlockEntity) return showShulkers.on();
            if (be instanceof SpawnerBlockEntity) return showSpawners.on();
            return false;
        }

        private static AABB single(BlockPos p, BlockEntity be) {
            if (be instanceof ChestBlockEntity || be instanceof EnderChestBlockEntity) {
                double e = 0.0625;
                return new AABB(p.getX() + e, p.getY(), p.getZ() + e, p.getX() + 1 - e, p.getY() + 0.875, p.getZ() + 1 - e);
            }
            return new AABB(p).inflate(0.002);
        }

        @Override
        public void onDisable() {
            hits.clear();
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p.tickCount % 5 != 0) return;
            int pcx = p.blockPosition().getX() >> 4;
            int pcz = p.blockPosition().getZ() >> 4;
            int r = chunks.asInt();
            double md = maxDist.value;
            double mdSq = md * md;

            List<Hit> found = new ArrayList<>();
            for (int cx = pcx - r; cx <= pcx + r; cx++) {
                for (int cz = pcz - r; cz <= pcz + r; cz++) {
                    LevelChunk chunk = c.level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    for (BlockEntity be : chunk.getBlockEntities().values()) {
                        if (be.isRemoved() || !wanted(be)) continue;
                        BlockPos pos = be.getBlockPos();
                        if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > mdSq) continue;
                        AABB box = single(pos, be);
                        String nm = TYPES[typeOf(be)];
                        if (be instanceof ChestBlockEntity) {
                            BlockState st = c.level.getBlockState(pos);
                            if (st.hasProperty(ChestBlock.TYPE) && st.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                                // double chest: draw once, from the RIGHT half, as one wide box
                                if (st.getValue(ChestBlock.TYPE) != ChestType.RIGHT) continue;
                                BlockPos other = pos.relative(ChestBlock.getConnectedDirection(st));
                                box = box.minmax(single(other, be));
                                nm = "Double " + nm;
                            }
                        }
                        found.add(new Hit(box, colorFor(be), nm));
                    }
                }
            }
            found.sort(java.util.Comparator.comparingDouble(h -> p.distanceToSqr(h.box().getCenter().x, h.box().getCenter().y, h.box().getCenter().z)));
            hits.clear();
            hits.addAll(found);
        }

        @Override
        public void onRender(Minecraft c) {
            LocalPlayer p = c.player;
            Vec3 from = p.getEyePosition().add(p.getLookAngle().scale(0.6));
            double md = maxDist.value;
            for (Hit h : hits) {
                float k = 1f;
                if (fade.on()) {
                    Vec3 ctr = h.box().getCenter();
                    double d = Math.sqrt(p.distanceToSqr(ctr.x, ctr.y, ctr.z));
                    k = (float) Math.max(0.35, 1.0 - 0.65 * (d / md));
                }
                if (fillA.value > 0) Draw.box(h.box(), h.color(), (float) fillA.value * k);
                if (outline.on()) Draw.outline(h.box(), h.color(), (float) outlineA.value * k, (float) thick.value);
                if (tracers.on()) Draw.line(from, h.box().getCenter(), h.color()[0], h.color()[1], h.color()[2], 0.7f * k);
            }
        }

        @Override
        public void onHud(net.minecraft.client.gui.GuiGraphics g, Minecraft c) {
            if (!distLabels.on() && !nameLabels.on()) return;
            LocalPlayer p = c.player;
            int n = 0;
            for (Hit h : hits) {
                if (n++ >= 24) break;
                Vec3 ctr = h.box().getCenter().add(0, 0.7, 0);
                StringBuilder sb = new StringBuilder();
                if (nameLabels.on()) sb.append(h.name());
                if (distLabels.on()) {
                    if (sb.length() > 0) sb.append("  ");
                    sb.append((int) Math.sqrt(p.distanceToSqr(ctr.x, ctr.y, ctr.z))).append("m");
                }
                float[] col = h.color();
                int argb = 0xFF000000 | ((int) (col[0] * 255) << 16) | ((int) (col[1] * 255) << 8) | (int) (col[2] * 255);
                Proj.label(g, c, ctr, sb.toString(), argb, (float) labelSize.value);
            }
        }
    }

    /** Ore finder: boxes around ores through walls (terrain itself stays solid). */
    public static class Nametags extends Feature {
        private final Setting range = num("Range", 48, 8, 128, 8);
        private final Map<Integer, Component> originalNames = new HashMap<>();
        private final Map<Integer, Boolean> originalVisible = new HashMap<>();

        public Nametags() {
            super("Nametags", Category.RENDER, "Shows mob names with their health above them.");
        }

        @Override
        public void onTick(Minecraft c) {
            for (Entity e : c.level.entitiesForRendering()) {
                if (!(e instanceof LivingEntity le) || e instanceof Player || !e.isAlive()) continue;
                if (c.player.distanceTo(e) > range.value) continue;
                int id = e.getId();
                if (!originalNames.containsKey(id)) {
                    originalNames.put(id, e.getCustomName());
                    originalVisible.put(id, e.isCustomNameVisible());
                }
                String name = e.getType().getDescription().getString();
                e.setCustomName(Component.literal(name + "  " + Math.round(le.getHealth()) + "/" + Math.round(le.getMaxHealth())));
                e.setCustomNameVisible(true);
            }
        }

        @Override
        public void onDisable() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null) {
                for (Map.Entry<Integer, Component> en : originalNames.entrySet()) {
                    Entity e = mc.level.getEntity(en.getKey());
                    if (e != null) {
                        e.setCustomName(en.getValue());
                        e.setCustomNameVisible(originalVisible.getOrDefault(en.getKey(), false));
                    }
                }
            }
            originalNames.clear();
            originalVisible.clear();
        }
    }

    /** Silhouettes through walls using the game's own glow outline. */
    public static class Chams extends Feature {
        private final Setting players = bool("Players", true);
        private final Setting mobs = bool("Mobs", false);

        public Chams() {
            super("Chams", Category.RENDER, "Glowing outlines on entities, visible through walls.");
        }

        private void apply(Minecraft c, boolean on) {
            if (c.level == null) return;
            for (Entity e : c.level.entitiesForRendering()) {
                if (e == c.player || !(e instanceof LivingEntity)) continue;
                boolean isPlayer = e instanceof Player;
                if ((isPlayer && players.on()) || (!isPlayer && mobs.on()) || !on) {
                    e.setGlowingTag(on);
                }
            }
        }

        @Override
        public void onTick(Minecraft c) {
            apply(c, true);
        }

        @Override
        public void onDisable() {
            apply(Minecraft.getInstance(), false);
        }
    }
}
