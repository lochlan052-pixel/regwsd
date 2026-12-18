package com.example.coconut;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class WorldFeatures {
    private WorldFeatures() {
    }

    /** Scans loaded chunks for storage blocks and spawners, prints them in chat, then switches itself off. */
    public static class StorageScan extends Feature {
        private final Setting radius = num("Chunks", 8, 2, 16, 1);

        public StorageScan() {
            super("StorageScan", Category.WORLD, "Lists nearby chests, barrels, shulkers and spawners in chat. Runs once.");
        }

        private static String label(BlockEntity be) {
            if (be instanceof ChestBlockEntity) return "Chest";
            if (be instanceof BarrelBlockEntity) return "Barrel";
            if (be instanceof ShulkerBoxBlockEntity) return "Shulker";
            if (be instanceof SpawnerBlockEntity) return "Spawner";
            if (be instanceof HopperBlockEntity) return "Hopper";
            if (be instanceof EnderChestBlockEntity) return "EnderChest";
            return null;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            int pcx = p.blockPosition().getX() >> 4;
            int pcz = p.blockPosition().getZ() >> 4;
            int r = radius.asInt();

            record Hit(String type, BlockPos pos, double dist) {}
            List<Hit> hits = new ArrayList<>();

            for (int cx = pcx - r; cx <= pcx + r; cx++) {
                for (int cz = pcz - r; cz <= pcz + r; cz++) {
                    LevelChunk chunk = c.level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    for (BlockEntity be : chunk.getBlockEntities().values()) {
                        String type = label(be);
                        if (type == null) continue;
                        BlockPos pos = be.getBlockPos();
                        hits.add(new Hit(type, pos, Math.sqrt(p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5))));
                    }
                }
            }

            hits.sort((a, b) -> Double.compare(a.dist(), b.dist()));
            if (hits.isEmpty()) {
                p.displayClientMessage(Component.literal("[StorageScan] Nothing found in " + r + " chunks."), false);
            } else {
                java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
                for (Hit h : hits) counts.merge(h.type(), 1, Integer::sum);
                p.displayClientMessage(Component.literal("[StorageScan] Found: " + counts), false);
                int shown = 0;
                for (Hit h : hits) {
                    if (h.type().equals("Hopper")) continue;
                    p.displayClientMessage(Component.literal("  " + h.type() + " at "
                            + h.pos().getX() + ", " + h.pos().getY() + ", " + h.pos().getZ()
                            + " (" + Math.round(h.dist()) + "m)"), false);
                    if (++shown >= 10) break;
                }
            }
            setEnabled(false);
        }
    }

    /** Moves everything out of an open chest, barrel, shulker box or hopper. */
    public static class ChestStealer extends Feature {
        private final Setting delay = num("Delay (ticks)", 1, 0, 10, 1);
        private int timer = 0;

        public ChestStealer() {
            super("ChestStealer", Category.PLAYER, "Quick-moves all items out of an open container.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.gameMode == null || c.screen == null) return;
            AbstractContainerMenu m = p.containerMenu;
            if (!(m instanceof ChestMenu || m instanceof ShulkerBoxMenu || m instanceof HopperMenu)) return;
            if (timer-- > 0) return;

            int containerSlots = m.slots.size() - 36;
            for (int i = 0; i < containerSlots; i++) {
                if (m.getSlot(i).hasItem()) {
                    c.gameMode.handleInventoryMouseClick(m.containerId, i, 0, ClickType.QUICK_MOVE, p);
                    timer = delay.asInt();
                    return;
                }
            }
        }
    }

    /** Breaks the closest block in range, one after another. */
    public static class Nuker extends Feature {
        private final Setting range = num("Range", 3, 1, 5, 1);
        private BlockPos current;

        public Nuker() {
            super("Nuker", Category.WORLD, "Automatically breaks nearby blocks.");
        }

        @Override
        public void onDisable() {
            current = null;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null) return;
            double limit = (range.value + 1) * (range.value + 1);

            if (current != null) {
                BlockState st = c.level.getBlockState(current);
                if (st.isAir() || p.distanceToSqr(current.getX() + 0.5, current.getY() + 0.5, current.getZ() + 0.5) > limit) {
                    current = null;
                }
            }

            if (current == null) {
                int r = range.asInt();
                BlockPos base = p.blockPosition();
                double best = Double.MAX_VALUE;
                for (BlockPos pos : BlockPos.betweenClosed(base.offset(-r, -r, -r), base.offset(r, r, r))) {
                    BlockState st = c.level.getBlockState(pos);
                    if (st.isAir() || !st.getFluidState().isEmpty() || st.getDestroySpeed(c.level, pos) < 0) continue;
                    double d = p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                    if (d < best && d <= limit) {
                        best = d;
                        current = pos.immutable();
                    }
                }
                if (current != null) {
                    c.gameMode.startDestroyBlock(current, Direction.UP);
                }
            }

            if (current != null) {
                c.gameMode.continueDestroyBlock(current, Direction.UP);
                p.swing(InteractionHand.MAIN_HAND);
            }
        }
    }

    /**
     * Guesses which chunks are freshly generated. Chunks with flowing liquid have been "ticked" before (old);
     * chunks with only still liquid look untouched (possibly new). It is a heuristic, so oceans can fool it.
     */
    public static class NewChunks extends Feature {
        private final Setting chunks = num("Show Chunks", 12, 4, 32, 2);
        private final Setting showOld = bool("Show Old", false);

        private final ArrayDeque<LevelChunk> queue = new ArrayDeque<>();
        private final Set<Long> newChunks = new HashSet<>();
        private final Set<Long> oldChunks = new HashSet<>();

        public NewChunks() {
            super("NewChunks", Category.WORLD, "Marks chunks that look newly generated (red) or old (green). Heuristic.");
            ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
                if (isEnabled() && queue.size() < 2000) queue.add(chunk);
            });
        }

        @Override
        public void onDisable() {
            queue.clear();
            newChunks.clear();
            oldChunks.clear();
        }

        @Override
        public void onTick(Minecraft c) {
            for (int n = 0; n < 3 && !queue.isEmpty(); n++) {
                LevelChunk chunk = queue.poll();
                boolean still = false;
                boolean flowing = false;
                for (LevelChunkSection s : chunk.getSections()) {
                    if (s.hasOnlyAir() || !s.maybeHas(st -> !st.getFluidState().isEmpty())) continue;
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                FluidState fs = s.getFluidState(x, y, z);
                                if (fs.isEmpty()) continue;
                                if (fs.isSource()) still = true;
                                else flowing = true;
                            }
                        }
                    }
                }
                long key = chunk.getPos().toLong();
                if (flowing) {
                    oldChunks.add(key);
                    newChunks.remove(key);
                } else if (still) {
                    newChunks.add(key);
                    oldChunks.remove(key);
                }
            }
        }

        private void drawSet(Minecraft c, Set<Long> set, float r, float g, float b) {
            LocalPlayer p = c.player;
            int pcx = p.blockPosition().getX() >> 4;
            int pcz = p.blockPosition().getZ() >> 4;
            int limit = chunks.asInt();
            double y = Math.floor(p.getY()) - 0.5;
            for (long key : set) {
                int cx = (int) (key & 0xFFFFFFFFL);
                int cz = (int) (key >>> 32);
                if (Math.abs(cx - pcx) > limit || Math.abs(cz - pcz) > limit) continue;
                Draw.box(cx * 16 + 0.5, y, cz * 16 + 0.5, cx * 16 + 15.5, y + 0.1, cz * 16 + 15.5, r, g, b, 0.3f);
            }
        }

        @Override
        public void onRender(Minecraft c) {
            drawSet(c, newChunks, 1.0f, 0.2f, 0.2f);
            if (showOld.on()) drawSet(c, oldChunks, 0.2f, 1.0f, 0.4f);
        }
    }

    /** Finds Nether portals and End portal frames in loaded chunks and draws them through walls. */
    public static class PortalFinder extends Feature {
        private final Setting chunks = num("Chunks", 8, 2, 16, 1);

        private record Hit(BlockPos pos, boolean endFrame) {}

        private final List<Hit> hits = new ArrayList<>();

        public PortalFinder() {
            super("PortalFinder", Category.WORLD, "Shows Nether portals (purple) and End portal frames (green) through walls.");
        }

        @Override
        public void onDisable() {
            hits.clear();
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p.tickCount % 40 != 0) return;

            List<Hit> found = new ArrayList<>();
            Scan.blocks(c, chunks.asInt(),
                    s -> s.is(Blocks.NETHER_PORTAL) || s.is(Blocks.END_PORTAL_FRAME) || s.is(Blocks.END_PORTAL),
                    (pos, state) -> {
                        if (found.size() < 600) found.add(new Hit(pos, !state.is(Blocks.NETHER_PORTAL)));
                    });
            hits.clear();
            hits.addAll(found);

            Hit nearest = null;
            double best = Double.MAX_VALUE;
            for (Hit h : hits) {
                double d = p.distanceToSqr(h.pos().getX() + 0.5, h.pos().getY() + 0.5, h.pos().getZ() + 0.5);
                if (d < best) {
                    best = d;
                    nearest = h;
                }
            }
            if (nearest != null) {
                p.displayClientMessage(Component.literal("Nearest "
                        + (nearest.endFrame() ? "End portal" : "Nether portal") + ": "
                        + Math.round(Math.sqrt(best)) + "m ("
                        + nearest.pos().getX() + ", " + nearest.pos().getY() + ", " + nearest.pos().getZ() + ")"), true);
            }
        }

        @Override
        public void onRender(Minecraft c) {
            for (Hit h : hits) {
                BlockPos p = h.pos();
                float r = h.endFrame() ? 0.3f : 0.7f;
                float g = h.endFrame() ? 1.0f : 0.25f;
                float b = h.endFrame() ? 0.5f : 1.0f;
                Draw.box(p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1, r, g, b, 0.3f);
                Draw.outline(p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1, r, g, b, 1.0f);
            }
        }
    }
}
