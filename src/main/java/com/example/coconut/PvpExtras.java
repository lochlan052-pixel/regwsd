package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Extra PvP modules: AutoPot, AutoGap, AutoShield, BowAim, TargetStrafe, EscapePearl. */
public final class PvpExtras {
    private PvpExtras() {
    }

    private static boolean enemyNear(Minecraft c, double range) {
        return Targets.nearest(c, range, true, false) != null;
    }

    /** Hotbar slot holding a splash potion whose name contains the word, or -1. Relies on English item names. */
    private static int splash(LocalPlayer p, String word) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(Items.SPLASH_POTION) && st.getHoverName().getString().toLowerCase().contains(word)) return i;
        }
        return -1;
    }

    public static class AutoPot extends Feature {
        private final Setting heal = num("Heal Below (health)", 10, 1, 19, 1);
        private final Setting cooldown = num("Cooldown (ticks)", 10, 2, 40, 1);
        private final Setting needEnemy = bool("Only Near Enemies", false);
        private final Setting enemyRange = num("Enemy Range", 10, 3, 30, 1);
        private int cd;
        private int restoreSlot = -1;
        private int restoreIn;

        public AutoPot() {
            super("AutoPot", Category.COMBAT, "Throws a Splash Potion of Healing at your feet when your health is low. Needs the potion in your hotbar.");
        }

        @Override
        public void onDisable() {
            cd = 0;
            restoreSlot = -1;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.gameMode == null) return;
            if (restoreSlot >= 0) {
                if (--restoreIn <= 0) {
                    p.getInventory().setSelectedSlot(restoreSlot);
                    restoreSlot = -1;
                }
                return;
            }
            if (cd > 0) {
                cd--;
                return;
            }
            if (c.screen != null || p.getHealth() > heal.value) return;
            if (needEnemy.on() && !enemyNear(c, enemyRange.value)) return;
            int slot = splash(p, "healing");
            if (slot < 0) return;
            int prev = p.getInventory().getSelectedSlot();
            p.getInventory().setSelectedSlot(slot);
            float oldPitch = p.getXRot();
            p.setXRot(90f);
            c.gameMode.useItem(p, InteractionHand.MAIN_HAND);
            p.setXRot(oldPitch);
            restoreSlot = prev;
            restoreIn = 2;
            cd = cooldown.asInt();
        }
    }

    public static class AutoGap extends Feature {
        private final Setting below = num("Eat Below (health)", 12, 1, 19, 1);
        private final Setting enchanted = bool("Prefer Enchanted", false);
        private final Setting needEnemy = bool("Only Near Enemies", false);
        private int prev = -1;
        private boolean pressing;
        private boolean sawUse;
        private int idle;

        public AutoGap() {
            super("AutoGap", Category.COMBAT, "Eats a golden apple from your hotbar when your health is low.");
        }

        private void stop(Minecraft c) {
            if (pressing) c.options.keyUse.setDown(false);
            pressing = false;
            sawUse = false;
            idle = 0;
            if (prev >= 0 && c.player != null) c.player.getInventory().setSelectedSlot(prev);
            prev = -1;
        }

        @Override
        public void onDisable() {
            stop(Minecraft.getInstance());
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null) {
                stop(c);
                return;
            }
            if (pressing) {
                if (p.isUsingItem()) sawUse = true;
                else if (sawUse || ++idle > 5) stop(c);
                return;
            }
            if (p.getHealth() > below.value || p.isUsingItem()) return;
            if (needEnemy.on() && !enemyNear(c, 12)) return;
            Inventory inv = p.getInventory();
            int slot = -1;
            for (int i = 0; i < 9; i++) {
                ItemStack st = inv.getItem(i);
                boolean ench = st.is(Items.ENCHANTED_GOLDEN_APPLE);
                if (!ench && !st.is(Items.GOLDEN_APPLE)) continue;
                if (slot < 0 || (enchanted.on() && ench)) slot = i;
            }
            if (slot < 0) return;
            prev = inv.getSelectedSlot();
            inv.setSelectedSlot(slot);
            c.options.keyUse.setDown(true);
            pressing = true;
        }
    }

    public static class AutoShield extends Feature {
        private final Setting range = num("Range", 4.5, 2.0, 8.0, 0.5);
        private final Setting when = mode("Block", 0, "Enemy Near", "While Recharging");
        private boolean pressing;

        public AutoShield() {
            super("AutoShield", Category.COMBAT, "Raises your shield automatically when an enemy is close. Needs a shield in a hand.");
        }

        private void release(Minecraft c) {
            if (pressing) c.options.keyUse.setDown(false);
            pressing = false;
        }

        @Override
        public void onDisable() {
            release(Minecraft.getInstance());
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            boolean shield = p.getOffhandItem().is(Items.SHIELD) || p.getMainHandItem().is(Items.SHIELD);
            boolean eating = p.getMainHandItem().has(DataComponents.FOOD);
            if (c.screen != null || !shield || eating) {
                release(c);
                return;
            }
            boolean want = enemyNear(c, range.value) && (when.asInt() == 0 || p.getAttackStrengthScale(0f) < 1f);
            if (want && !pressing) {
                c.options.keyUse.setDown(true);
                pressing = true;
            } else if (!want) {
                release(c);
            }
        }
    }

    public static class BowAim extends Feature {
        private final Setting range = num("Range", 60, 10, 120, 5);
        private final Setting fov = num("FOV", 60, 10, 360, 10);
        private final Setting speed = num("Rotation Speed", 25, 5, 180, 5);
        private final Setting lead = bool("Predict Movement", true);
        private final Setting autoRelease = bool("Auto Release At Full Charge", false);
        private final Setting walls = bool("Through Walls", false);

        public BowAim() {
            super("BowAim", Category.COMBAT, "While you draw a bow, aims at the target with drop and movement prediction.");
        }

        /** Height of an arrow (relative to the launch point) after travelling horizontally 'dist' blocks. */
        private static double heightAt(double v, double pitchDeg, double dist) {
            double r = Math.toRadians(pitchDeg);
            double vx = v * Math.cos(r);
            double vy = v * Math.sin(r);
            double x = 0;
            double y = 0;
            for (int i = 0; i < 300; i++) {
                double nx = x + vx;
                double ny = y + vy;
                if (nx >= dist) {
                    double t = vx <= 0 ? 0 : (dist - x) / vx;
                    return y + (ny - y) * t;
                }
                x = nx;
                y = ny;
                vx *= 0.99;
                vy = vy * 0.99 - 0.05;
            }
            return -1000;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || !p.isUsingItem() || !p.getUseItem().is(Items.BOW)) return;
            double f = p.getTicksUsingItem() / 20.0;
            double power = Math.min(1.0, (f * f + f * 2.0) / 3.0);
            if (power < 0.15) return;
            double v = power * 3.0;

            Targets.Filter flt = new Targets.Filter();
            flt.range = range.value;
            flt.players = true;
            flt.walls = walls.on();
            flt.fov = fov.value;
            flt.sort = 3;
            LivingEntity t = Targets.pick(c, flt);
            if (t == null) return;

            Vec3 eye = p.getEyePosition();
            Vec3 pos = t.getBoundingBox().getCenter();
            Vec3 perTick = new Vec3(t.getX() - t.xo, t.getY() - t.yo, t.getZ() - t.zo);
            for (int i = 0; i < 3; i++) {
                Vec3 at = lead.on() ? pos.add(perTick.scale(eye.distanceTo(pos) / Math.max(0.5, v) * 0.9)) : pos;
                pos = at;
            }
            double dx = pos.x - eye.x;
            double dz = pos.z - eye.z;
            double dist = Math.sqrt(dx * dx + dz * dz);
            double dy = pos.y - eye.y;
            double lo = -45;
            double hi = 60;
            for (int i = 0; i < 18; i++) {
                double mid = (lo + hi) / 2;
                if (heightAt(v, mid, dist) < dy) lo = mid;
                else hi = mid;
            }
            float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
            float pitch = (float) -((lo + hi) / 2);
            float step = (float) speed.value;
            float dYaw = net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(yaw - p.getYRot()), -step, step);
            float dPitch = net.minecraft.util.Mth.clamp(pitch - p.getXRot(), -step, step);
            p.setYRot(p.getYRot() + dYaw);
            p.setXRot(net.minecraft.util.Mth.clamp(p.getXRot() + dPitch, -90f, 90f));

            if (autoRelease.on() && power >= 0.99 && Math.abs(yaw - p.getYRot()) < 2 && Math.abs(pitch - p.getXRot()) < 2) {
                c.options.keyUse.setDown(false);
            }
        }
    }

    public static class TargetStrafe extends Feature {
        private final Setting range = num("Range", 5.0, 2.0, 8.0, 0.5);
        private final Setting distance = num("Keep Distance", 3.0, 1.5, 5.0, 0.1);
        private final Setting speed = num("Strafe Speed", 0.22, 0.05, 0.4, 0.01);
        private final Setting holdAttack = bool("Only While Attacking", true);
        private final Setting needForward = bool("Only While Moving Forward", false);
        private int dir = 1;

        public TargetStrafe() {
            super("TargetStrafe", Category.COMBAT, "Circles around the nearest player while you fight. Flips direction when you hit a wall.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || p.isFallFlying() || p.isInWater()) return;
            if (holdAttack.on() && !c.options.keyAttack.isDown()) return;
            if (needForward.on() && !c.options.keyUp.isDown()) return;
            LivingEntity t = Targets.nearest(c, range.value, true, false);
            if (t == null) return;
            if (p.horizontalCollision) dir = -dir;
            double dx = t.getX() - p.getX();
            double dz = t.getZ() - p.getZ();
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d < 0.01) return;
            double nx = dx / d;
            double nz = dz / d;
            double radial = Math.max(-0.12, Math.min(0.12, (d - distance.value) * 0.15));
            double sx = -nz * dir * speed.value + nx * radial;
            double sz = nx * dir * speed.value + nz * radial;
            Vec3 v = p.getDeltaMovement();
            p.setDeltaMovement(v.x * 0.5 + sx, v.y, v.z * 0.5 + sz);
        }
    }

    public static class EscapePearl extends Feature {
        private final Setting health = num("Escape Below (health)", 6, 1, 19, 1);
        private final Setting range = num("Enemy Range", 8, 3, 20, 1);
        private final Setting cooldown = num("Cooldown (ticks)", 60, 20, 200, 10);
        private final Setting pitch = num("Throw Pitch", -30, -60, 0, 5);
        private int cd;
        private int restoreSlot = -1;
        private int restoreIn;

        public EscapePearl() {
            super("EscapePearl", Category.COMBAT, "Throws an Ender Pearl away from the nearest enemy when your health is low. The landing spot is not checked, so know your terrain.");
        }

        @Override
        public void onDisable() {
            cd = 0;
            restoreSlot = -1;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.gameMode == null) return;
            if (restoreSlot >= 0) {
                if (--restoreIn <= 0) {
                    p.getInventory().setSelectedSlot(restoreSlot);
                    restoreSlot = -1;
                }
                return;
            }
            if (cd > 0) {
                cd--;
                return;
            }
            if (c.screen != null || p.getHealth() > health.value) return;
            LivingEntity t = Targets.nearest(c, range.value, true, false);
            if (t == null) return;
            Inventory inv = p.getInventory();
            int slot = -1;
            for (int i = 0; i < 9; i++) {
                if (inv.getItem(i).is(Items.ENDER_PEARL)) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0) return;
            int prev = inv.getSelectedSlot();
            inv.setSelectedSlot(slot);
            float oy = p.getYRot();
            float ox = p.getXRot();
            p.setYRot(Targets.yawTo(p, t.position()) + 180f);
            p.setXRot((float) pitch.value);
            c.gameMode.useItem(p, InteractionHand.MAIN_HAND);
            p.setYRot(oy);
            p.setXRot(ox);
            restoreSlot = prev;
            restoreIn = 2;
            cd = cooldown.asInt();
        }
    }

    public static class MaceKill extends Feature {
        private final Setting height = num("Fake Fall Height", 22, 4, 60, 1);
        private final Setting onlyGround = bool("Only When On Ground", true);
        private final Setting manual = bool("Also On Manual Clicks", true);
        private final Setting equip = bool("Equip Mace From Hotbar", true);
        private final Setting minCharge = num("Min Charge %", 95, 50, 100, 5);
        private final Setting skipBlocking = bool("Skip Blocking Targets", true);
        private int cooldown;

        public MaceKill() {
            super("MaceKill", Category.COMBAT, "Makes a mace hit count as a long fall even from the ground (fake fall packets), so it smashes like it normally would after a big drop. If a hit does not land you take the fall damage, so use Skip Blocking Targets.");
            groupOf("Smash", "Fake Fall Height", "Only When On Ground", "Min Charge %", "Skip Blocking Targets");
            groupOf("Convenience", "Also On Manual Clicks", "Equip Mace From Hotbar");
        }

        /** Sends fake upward then downward movement so the server counts a long fall right before the hit. */
        static void prepare(Minecraft c, LocalPlayer p, Entity target, Feature f) {
            if (c.level == null || p.connection == null || p.isFallFlying() || p.isInWater() || p.isPassenger()) return;
            if (!p.getMainHandItem().is(Items.MACE)) return;
            if (f.s("Only When On Ground").on() && !p.onGround()) return;
            if (p.fallDistance > 2.0) return;
            if (p.getAttackStrengthScale(0f) < f.s("Min Charge %").value / 100.0) return;
            if (f.s("Skip Blocking Targets").on() && target instanceof LivingEntity le && le.isBlocking()) return;

            double want = f.s("Fake Fall Height").value;
            double free = 0;
            for (double h = 1; h <= want; h += 1) {
                AABB box = p.getBoundingBox().move(0, h, 0);
                if (!c.level.noCollision(p, box)) break;
                free = h;
            }
            if (free < 3) return;
            double x = p.getX();
            double y = p.getY();
            double z = p.getZ();
            double cur = 0;
            while (cur < free) {
                cur = Math.min(free, cur + 8);
                p.connection.send(new ServerboundMovePlayerPacket.Pos(x, y + cur, z, false, false));
            }
            while (cur > 0) {
                cur = Math.max(0, cur - 8);
                p.connection.send(new ServerboundMovePlayerPacket.Pos(x, y + cur, z, false, false));
            }
        }

        @Override
        public void onPreTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p == null) return;
            if (cooldown > 0) cooldown--;
            if (c.screen != null || c.gameMode == null) return;
            if (equip.on() && c.options.keyAttack.isDown() && !p.getMainHandItem().is(Items.MACE)
                    && c.hitResult instanceof EntityHitResult) {
                Inventory inv = p.getInventory();
                for (int i = 0; i < 9; i++) {
                    if (inv.getItem(i).is(Items.MACE)) {
                        inv.setSelectedSlot(i);
                        break;
                    }
                }
            }
            if (!manual.on() || cooldown > 0 || !c.options.keyAttack.isDown()) return;
            if (c.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity t
                    && Targets.valid(p, t, 6.0, true, true)) {
                prepare(c, p, t, this);
                cooldown = 10;
            }
        }

        @Override
        public void onTick(Minecraft c) {
        }
    }

    public static class Surround extends Feature {
        private final Setting perTick = num("Blocks Per Tick", 2, 1, 4, 1);
        private final Setting onlyGround = bool("Only On Ground", true);
        private final Setting autoOff = bool("Turn Off If I Move Away", true);
        private BlockPos origin;
        private int prev = -1;

        public Surround() {
            super("Surround", Category.COMBAT, "Places obsidian on the four sides of your feet. Needs obsidian in your hotbar. Good against crystal damage.");
        }

        @Override
        public void onDisable() {
            origin = null;
            Minecraft c = Minecraft.getInstance();
            if (prev >= 0 && c.player != null) c.player.getInventory().setSelectedSlot(prev);
            prev = -1;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null || c.level == null) return;
            if (onlyGround.on() && !p.onGround()) return;
            BlockPos feet = p.blockPosition();
            if (origin == null) origin = feet;
            if (autoOff.on() && (Math.abs(feet.getX() - origin.getX()) > 0 || Math.abs(feet.getZ() - origin.getZ()) > 0
                    || Math.abs(feet.getY() - origin.getY()) > 1)) {
                setEnabled(false);
                return;
            }
            Inventory inv = p.getInventory();
            int slot = -1;
            for (int i = 0; i < 9; i++) {
                if (inv.getItem(i).is(Items.OBSIDIAN)) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0) return;
            int placed = 0;
            for (Direction d : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
                if (placed >= perTick.asInt()) break;
                BlockPos pos = feet.relative(d);
                BlockPos support = pos.below();
                BlockState st = c.level.getBlockState(pos);
                if (!st.canBeReplaced()) continue;
                if (!c.level.getBlockState(support).isFaceSturdy(c.level, support, Direction.UP)) continue;
                if (prev < 0) prev = inv.getSelectedSlot();
                inv.setSelectedSlot(slot);
                Vec3 hitVec = Vec3.atCenterOf(support).add(0, 0.5, 0);
                c.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hitVec, Direction.UP, support, false));
                p.swing(InteractionHand.MAIN_HAND);
                placed++;
            }
            if (placed == 0 && prev >= 0) {
                inv.setSelectedSlot(prev);
                prev = -1;
            }
        }
    }

    public static class AutoWeb extends Feature {
        private final Setting range = num("Range", 4.5, 2.0, 5.5, 0.5);
        private final Setting delay = num("Delay (ticks)", 12, 2, 60, 1);
        private final Setting onlyAttack = bool("Only While Attacking", false);
        private int cd;
        private int restore = -1;

        public AutoWeb() {
            super("AutoWeb", Category.COMBAT, "Places a cobweb on the block the nearest player is standing in. Needs cobwebs in your hotbar.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.gameMode == null || c.level == null) return;
            if (restore >= 0) {
                p.getInventory().setSelectedSlot(restore);
                restore = -1;
            }
            if (cd > 0) {
                cd--;
                return;
            }
            if (c.screen != null || (onlyAttack.on() && !c.options.keyAttack.isDown())) return;
            LivingEntity t = Targets.nearest(c, range.value, true, false);
            if (t == null || !t.onGround()) return;
            BlockPos at = t.blockPosition();
            BlockPos support = at.below();
            if (!c.level.getBlockState(at).canBeReplaced()) return;
            if (!c.level.getBlockState(support).isFaceSturdy(c.level, support, Direction.UP)) return;
            Inventory inv = p.getInventory();
            int slot = -1;
            for (int i = 0; i < 9; i++) {
                if (inv.getItem(i).is(Items.COBWEB)) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0) return;
            restore = inv.getSelectedSlot();
            inv.setSelectedSlot(slot);
            Vec3 hitVec = Vec3.atCenterOf(support).add(0, 0.5, 0);
            c.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hitVec, Direction.UP, support, false));
            p.swing(InteractionHand.MAIN_HAND);
            cd = delay.asInt();
        }
    }

    public static class AutoRefill extends Feature {
        private final Setting delay = num("Delay (ticks)", 4, 1, 20, 1);
        private final Setting potions = bool("Splash Potions", true);
        private final Setting apples = bool("Golden Apples", true);
        private final Setting pearls = bool("Ender Pearls", true);
        private final Setting totems = bool("Totems", true);
        private final Setting blocks = bool("Obsidian And Cobwebs", true);
        private final Setting crystals = bool("End Crystals", true);

        public AutoRefill() {
            super("AutoRefill", Category.COMBAT, "Moves PvP items from your inventory into empty hotbar slots, so you never run dry mid fight.");
            groupOf("Items", "Splash Potions", "Golden Apples", "Ender Pearls", "Totems", "Obsidian And Cobwebs", "End Crystals");
        }

        private boolean wanted(ItemStack st) {
            if (st.isEmpty()) return false;
            return (potions.on() && st.is(Items.SPLASH_POTION)) || (apples.on() && (st.is(Items.GOLDEN_APPLE) || st.is(Items.ENCHANTED_GOLDEN_APPLE)))
                    || (pearls.on() && st.is(Items.ENDER_PEARL)) || (totems.on() && st.is(Items.TOTEM_OF_UNDYING))
                    || (blocks.on() && (st.is(Items.OBSIDIAN) || st.is(Items.COBWEB))) || (crystals.on() && st.is(Items.END_CRYSTAL));
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null || p.tickCount % delay.asInt() != 0) return;
            Inventory inv = p.getInventory();
            for (int h = 0; h < 9; h++) {
                if (!inv.getItem(h).isEmpty()) continue;
                for (int i = 9; i < 36; i++) {
                    if (wanted(inv.getItem(i))) {
                        c.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, i, h, ClickType.SWAP, p);
                        return;
                    }
                }
            }
        }
    }

    public static class PvpAlerts extends Feature {
        private final Setting enemy = bool("Enemy Comes Near", true);
        private final Setting enemyRange = num("Enemy Alert Range", 24, 6, 64, 2);
        private final Setting totemWarn = bool("Low Totem Warning", true);
        private final Setting totemMin = num("Warn At Totems", 2, 0, 8, 1);
        private final Setting lowHp = bool("Low Health Warning", true);
        private final Setting hpBelow = num("Warn Below Health", 6, 1, 19, 1);
        private final Set<UUID> near = new HashSet<>();
        private int lastTotems = -1;
        private boolean lowWarned;

        public PvpAlerts() {
            super("PvpAlerts", Category.COMBAT, "Pop-up warnings: an enemy player coming close, running low on totems, and low health.");
            groupOf("Enemies", "Enemy Comes Near", "Enemy Alert Range");
            groupOf("Totems", "Low Totem Warning", "Warn At Totems");
            groupOf("Health", "Low Health Warning", "Warn Below Health");
        }

        @Override
        public void onDisable() {
            near.clear();
            lastTotems = -1;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.level == null || p.tickCount % 5 != 0) return;
            if (enemy.on()) {
                Set<UUID> now = new HashSet<>();
                for (Player o : c.level.players()) {
                    if (o == p || Targets.isFriend(o) || o.isSpectator()) continue;
                    if (p.distanceTo(o) <= enemyRange.value) {
                        now.add(o.getUUID());
                        if (!near.contains(o.getUUID())) {
                            Notifications.push("Enemy near", o.getName().getString() + " is " + (int) p.distanceTo(o) + " blocks away", 0xFFFF4D6D);
                        }
                    }
                }
                near.clear();
                near.addAll(now);
            }
            if (totemWarn.on()) {
                int n = p.getOffhandItem().is(Items.TOTEM_OF_UNDYING) ? p.getOffhandItem().getCount() : 0;
                Inventory inv = p.getInventory();
                for (int i = 0; i < 36; i++) if (inv.getItem(i).is(Items.TOTEM_OF_UNDYING)) n += inv.getItem(i).getCount();
                if (n != lastTotems && n <= totemMin.asInt() && lastTotems != -1 && n < lastTotems) {
                    Notifications.push("Totems", n + " totem" + (n == 1 ? "" : "s") + " left", 0xFFFFC857);
                }
                lastTotems = n;
            }
            if (lowHp.on()) {
                boolean low = p.getHealth() <= hpBelow.value;
                if (low && !lowWarned) Notifications.push("Low health", String.format("%.1f hearts left", p.getHealth() / 2.0), 0xFFFF4D6D);
                lowWarned = low;
            }
        }
    }
}
