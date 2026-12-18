package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class WorldExtras {
    private WorldExtras() {
    }

    private static void say(Minecraft c, String s) {
        if (c.player != null) c.player.displayClientMessage(Component.literal("[Coconut] " + s), false);
        Notifications.push("Scanner", s, 0xFF3DDC97);
    }

    public static class BlockOverlay extends Feature {
        private final Setting fill = num("Fill", 0.15, 0.0, 0.6, 0.05);
        private final Setting outline = bool("Outline", true);
        private final Setting colour = mode("Colour", 0, "Cyan", "Pink", "Gold", "White");

        public BlockOverlay() {
            super("BlockOverlay", Category.RENDER, "Highlights the block you are looking at.");
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onRender(Minecraft c) {
            if (!(c.hitResult instanceof BlockHitResult bh) || bh.getType() != HitResult.Type.BLOCK) return;
            BlockPos pos = bh.getBlockPos();
            BlockState st = c.level.getBlockState(pos);
            if (st.isAir()) return;
            AABB bb = st.getShape(c.level, pos).isEmpty() ? new AABB(pos) : st.getShape(c.level, pos).bounds().move(pos);
            bb = bb.inflate(0.002);
            float[] col = switch (colour.asInt()) {
                case 1 -> new float[]{1f, 0.45f, 0.7f};
                case 2 -> new float[]{1f, 0.82f, 0.4f};
                case 3 -> new float[]{1f, 1f, 1f};
                default -> new float[]{0.36f, 0.88f, 0.9f};
            };
            if (fill.value > 0) Draw.box(bb, col, (float) fill.value);
            if (outline.on()) Draw.outline(bb, col, 0.95f);
        }
    }

    public static class Scaffold extends Feature {
        private final Setting expand = num("Expand", 0, 0, 3, 1);
        private final Setting switchBack = bool("Switch Back", true);
        private int prev = -1;

        public Scaffold() {
            super("Scaffold", Category.WORLD, "Places blocks under your feet as you walk.");
        }

        private static int findBlock(Inventory inv) {
            for (int i = 0; i < 9; i++) {
                ItemStack st = inv.getItem(i);
                if (st.getItem() instanceof BlockItem bi && !st.isEmpty()) {
                    Block b = bi.getBlock();
                    if (b == Blocks.TNT || b == Blocks.SAND || b == Blocks.GRAVEL || b == Blocks.CHEST
                            || b == Blocks.TRAPPED_CHEST || b == Blocks.ENDER_CHEST || b == Blocks.CRAFTING_TABLE
                            || b == Blocks.FURNACE) continue;
                    return i;
                }
            }
            return -1;
        }

        private boolean place(Minecraft c, BlockPos target) {
            if (!c.level.getBlockState(target).canBeReplaced()) return false;
            for (Direction d : Direction.values()) {
                BlockPos n = target.relative(d);
                if (c.level.getBlockState(n).isAir() || c.level.getBlockState(n).canBeReplaced()) continue;
                Direction face = d.getOpposite();
                Vec3 hitPos = Vec3.atCenterOf(n).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
                BlockHitResult hit = new BlockHitResult(hitPos, face, n, false);
                if (c.gameMode.useItemOn(c.player, InteractionHand.MAIN_HAND, hit).consumesAction()) {
                    c.player.swing(InteractionHand.MAIN_HAND);
                    return true;
                }
            }
            return false;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null) return;
            Inventory inv = p.getInventory();
            int slot = findBlock(inv);
            if (slot < 0) return;
            if (inv.getSelectedSlot() != slot) {
                if (prev < 0) prev = inv.getSelectedSlot();
                inv.setSelectedSlot(slot);
            }
            BlockPos below = BlockPos.containing(p.getX(), p.getY() - 1.0, p.getZ());
            if (place(c, below)) return;
            int e = expand.asInt();
            if (e > 0) {
                Vec3 look = p.getLookAngle();
                for (int i = 1; i <= e; i++) {
                    BlockPos ahead = below.offset((int) Math.round(look.x * i), 0, (int) Math.round(look.z * i));
                    if (place(c, ahead)) return;
                }
            }
        }

        @Override
        public void onDisable() {
            Minecraft c = Minecraft.getInstance();
            if (prev >= 0 && switchBack.on() && c.player != null) c.player.getInventory().setSelectedSlot(prev);
            prev = -1;
        }
    }

    public static class FastBreak extends Feature {
        private final Setting mult = num("Speed", 1.6, 1.0, 5.0, 0.1);

        public FastBreak() {
            super("FastBreak", Category.WORLD, "Mine blocks faster.");
        }

        @Override
        public void onTick(Minecraft c) {
            AttributeInstance a = c.player.getAttribute(Attributes.BLOCK_BREAK_SPEED);
            if (a != null && Math.abs(a.getBaseValue() - mult.value) > 0.0005) a.setBaseValue(mult.value);
        }

        @Override
        public void onDisable() {
            LocalPlayer p = Minecraft.getInstance().player;
            if (p == null) return;
            AttributeInstance a = p.getAttribute(Attributes.BLOCK_BREAK_SPEED);
            if (a != null) a.setBaseValue(1.0);
        }
    }

    public static class AutoMine extends Feature {
        private final Setting forward = bool("Walk Forward", false);

        public AutoMine() {
            super("AutoMine", Category.WORLD, "Holds the attack button down for you (and optionally walks forward).");
        }

        @Override
        public void onTick(Minecraft c) {
            if (c.screen != null) return;
            c.options.keyAttack.setDown(true);
            if (forward.on()) c.options.keyUp.setDown(true);
        }

        @Override
        public void onDisable() {
            Minecraft c = Minecraft.getInstance();
            c.options.keyAttack.setDown(false);
            c.options.keyUp.setDown(false);
        }
    }

    public static class AutoFarm extends Feature {
        private final Setting range = num("Range", 4, 1, 5, 1);
        private final Setting replant = bool("Replant", true);
        private final Setting delay = num("Delay (ticks)", 2, 1, 10, 1);

        public AutoFarm() {
            super("AutoFarm", Category.WORLD, "Harvests fully grown crops nearby and replants them.");
        }

        private static boolean isSeed(ItemStack st) {
            Item i = st.getItem();
            return i == Items.WHEAT_SEEDS || i == Items.CARROT || i == Items.POTATO || i == Items.BEETROOT_SEEDS;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null || p.tickCount % delay.asInt() != 0) return;
            int r = range.asInt();
            BlockPos base = p.blockPosition();
            for (BlockPos pos : BlockPos.betweenClosed(base.offset(-r, -1, -r), base.offset(r, 1, r))) {
                BlockState st = c.level.getBlockState(pos);
                if (st.getBlock() instanceof CropBlock crop && crop.isMaxAge(st)) {
                    c.gameMode.startDestroyBlock(pos.immutable(), Direction.UP);
                    p.swing(InteractionHand.MAIN_HAND);
                    return;
                }
            }
            if (!replant.on()) return;
            Inventory inv = p.getInventory();
            int seedSlot = -1;
            for (int i = 0; i < 9; i++) {
                if (isSeed(inv.getItem(i))) {
                    seedSlot = i;
                    break;
                }
            }
            if (seedSlot < 0) return;
            for (BlockPos pos : BlockPos.betweenClosed(base.offset(-r, -2, -r), base.offset(r, 0, r))) {
                if (c.level.getBlockState(pos).is(Blocks.FARMLAND) && c.level.getBlockState(pos.above()).isAir()) {
                    if (inv.getSelectedSlot() != seedSlot) {
                        inv.setSelectedSlot(seedSlot);
                        return;
                    }
                    BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos.immutable(), false);
                    c.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit);
                    p.swing(InteractionHand.MAIN_HAND);
                    return;
                }
            }
        }
    }

    /** Scores every loaded chunk by how much storage it holds and flags the likely stashes and bases. */
    public static class StashFinder extends Feature {
        private final Setting chunks = num("Chunks", 8, 2, 16, 1);
        private final Setting minScore = num("Min Score", 8, 2, 100, 1);
        private final Setting interval = num("Scan Interval (ticks)", 40, 10, 200, 10);
        private final Setting chests = bool("Count Chests", true);
        private final Setting barrels = bool("Count Barrels", true);
        private final Setting shulkers = bool("Count Shulkers", true);
        private final Setting hoppers = bool("Count Hoppers", false);
        private final Setting droppers = bool("Count Dispensers and Droppers", false);
        private final Setting furnaces = bool("Count Furnaces", false);
        private final Setting shulkerWeight = num("Shulker Weight", 3, 1, 10, 1);
        private final Setting ignoreNear = num("Ignore Within (blocks)", 0, 0, 128, 8);
        private final Setting boxes = bool("Highlight Containers", true);
        private final Setting outline = bool("Chunk Outline", true);
        private final Setting beam = bool("Beam", true);
        private final Setting alert = mode("Alert", 0, "Chat and Toast", "Toast Only", "Off");
        private final Setting autoWp = bool("Auto Waypoint", false);

        private static final class Stash {
            int score;
            int cx, cz;
            final List<BlockPos> pos = new ArrayList<>();
        }

        private final Map<Long, Stash> found = new HashMap<>();
        private final Set<Long> alerted = new HashSet<>();
        private int wpCount;

        public StashFinder() {
            super("StashFinder", Category.WORLD, "Scores chunks by how much storage they hold and highlights likely stashes.");
        }

        @Override
        public void onDisable() {
            found.clear();
            alerted.clear();
        }

        private int weight(BlockEntity be) {
            if (be instanceof ChestBlockEntity) return chests.on() ? 1 : 0;
            if (be instanceof BarrelBlockEntity) return barrels.on() ? 1 : 0;
            if (be instanceof ShulkerBoxBlockEntity) return shulkers.on() ? shulkerWeight.asInt() : 0;
            if (be instanceof HopperBlockEntity) return hoppers.on() ? 1 : 0;
            if (be instanceof DispenserBlockEntity) return droppers.on() ? 1 : 0;
            if (be instanceof AbstractFurnaceBlockEntity) return furnaces.on() ? 1 : 0;
            return 0;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p.tickCount % interval.asInt() != 0) return;
            int pcx = p.blockPosition().getX() >> 4;
            int pcz = p.blockPosition().getZ() >> 4;
            int r = chunks.asInt();
            double ignore = ignoreNear.value;
            found.clear();
            for (int cx = pcx - r; cx <= pcx + r; cx++) {
                for (int cz = pcz - r; cz <= pcz + r; cz++) {
                    LevelChunk chunk = c.level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    if (ignore > 0 && Math.hypot(cx * 16 + 8 - p.getX(), cz * 16 + 8 - p.getZ()) < ignore) continue;
                    Stash st = new Stash();
                    st.cx = cx;
                    st.cz = cz;
                    for (BlockEntity be : chunk.getBlockEntities().values()) {
                        int w = weight(be);
                        if (w > 0) {
                            st.score += w;
                            st.pos.add(be.getBlockPos());
                        }
                    }
                    if (st.score < minScore.asInt()) continue;
                    long key = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
                    found.put(key, st);
                    if (alerted.add(key)) {
                        int x = cx * 16 + 8;
                        int z = cz * 16 + 8;
                        if (alert.asInt() == 0) say(c, "Stash score " + st.score + " (" + st.pos.size() + " containers) near " + x + ", " + z);
                        else if (alert.asInt() == 1) Notifications.push("Stash found", "Score " + st.score + " near " + x + ", " + z, 0xFFFF9F43);
                        if (autoWp.on()) {
                            int y = st.pos.get(0).getY();
                            CoconutClient.CONFIG.waypoints.add(new ModConfig.Waypoint("Stash " + (++wpCount), c.level.dimension().toString(), x, y, z));
                        }
                    }
                }
            }
        }

        @Override
        public void onRender(Minecraft c) {
            double py = c.player.getY();
            for (Stash st : found.values()) {
                float heat = Math.min(1f, st.score / (float) (minScore.asInt() * 3));
                float[] col = {1.0f, 0.75f - 0.55f * heat, 0.15f};
                double x0 = st.cx * 16.0;
                double z0 = st.cz * 16.0;
                if (outline.on()) Draw.outline(x0, py - 8, z0, x0 + 16, py + 12, z0 + 16, col[0], col[1], col[2], 0.9f);
                if (beam.on()) Draw.line(new Vec3(x0 + 8, py - 40, z0 + 8), new Vec3(x0 + 8, py + 80, z0 + 8), col[0], col[1], col[2], 0.8f);
                if (boxes.on()) {
                    for (BlockPos pos : st.pos) {
                        AABB bb = new AABB(pos).inflate(0.002);
                        Draw.box(bb, col, 0.22f);
                        Draw.outline(bb, col, 0.9f);
                    }
                }
            }
        }
    }
}
