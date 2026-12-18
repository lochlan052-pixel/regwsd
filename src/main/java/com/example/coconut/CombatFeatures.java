package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public final class CombatFeatures {
    private CombatFeatures() {
    }

    /** Can this player land a critical hit right now (falling, not in water / on a ladder)? */
    static boolean critReady(LocalPlayer p) {
        return !p.onGround() && p.fallDistance > 0 && !p.onClimbable() && !p.isInWater() && !p.isPassenger();
    }

    /** Switches the hotbar to an axe when the target is blocking with a shield. Returns true if it switched. */
    static boolean shieldBreakSwap(LocalPlayer p, LivingEntity t) {
        if (!t.isBlocking()) return false;
        Inventory inv = p.getInventory();
        if (p.getMainHandItem().is(ItemTags.AXES)) return true;
        int best = -1;
        int bestTier = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.is(ItemTags.AXES)) continue;
            int tier = CombatExtras.AutoWeapon.tier(st);
            if (tier > bestTier) {
                bestTier = tier;
                best = i;
            }
        }
        if (best < 0) return false;
        inv.setSelectedSlot(best);
        return true;
    }

    public static class KillAura extends Feature {
        private final Setting range = num("Range", 3.6, 2.0, 6.0, 0.1);
        private final Setting priority = mode("Priority", 0, "Distance", "Health", "Armor", "Angle");
        private final Setting targetMode = mode("Target Mode", 0, "Sticky", "Switch");
        private final Setting players = bool("Players", true);
        private final Setting mobs = bool("Mobs", false);
        private final Setting walls = bool("Through Walls", false);
        private final Setting fov = num("FOV", 360, 30, 360, 10);
        private final Setting invisible = bool("Hit Invisible", true);
        private final Setting teammates = bool("Ignore Teammates", true);
        private final Setting npcs = bool("Ignore Fake Players (NPCs)", true);
        private final Setting minCharge = num("Min Charge %", 100, 30, 100, 5);
        private final Setting extraDelay = num("Extra Delay (ticks)", 0, 0, 10, 1);
        private final Setting rotate = mode("Rotate", 1, "Off", "Smooth", "Snap");
        private final Setting rotSpeed = num("Rotation Speed", 40, 5, 180, 5);
        private final Setting aimPart = mode("Aim At", 0, "Chest", "Head", "Closest");
        private final Setting crit = mode("Criticals", 0, "Off", "Wait For Fall");
        private final Setting critWait = num("Crit Wait (ticks)", 14, 2, 30, 1);
        private final Setting onlyWeapon = bool("Only With Weapon", true);
        private final Setting shield = bool("Shield Break (axe)", true);
        private final Setting pauseUse = bool("Pause While Eating", true);
        private final Setting holdOnly = bool("Only While Holding Attack", false);
        private final Setting multi = bool("Multi Hit", false);
        private final Setting maxTargets = num("Max Targets", 3, 2, 8, 1);
        private final Setting stopLow = num("Stop Below My Health", 0, 0, 19, 1);
        private final Setting swing = bool("Swing Arm", true);

        private LivingEntity target;
        private int waited;
        private int delay;

        public KillAura() {
            super("KillAura", Category.COMBAT, "Attacks the best target in range. Priority, FOV, wall check, smooth aiming, crit waiting and shield breaking.");
            groupOf("Targeting", "Range", "Priority", "Target Mode", "Players", "Mobs", "Through Walls", "FOV", "Hit Invisible", "Ignore Teammates", "Ignore Fake Players (NPCs)");
            groupOf("Timing", "Min Charge %", "Extra Delay (ticks)", "Criticals", "Crit Wait (ticks)");
            groupOf("Aiming", "Rotate", "Rotation Speed", "Aim At");
            groupOf("Extras", "Only With Weapon", "Shield Break (axe)", "Pause While Eating", "Only While Holding Attack", "Multi Hit", "Max Targets", "Stop Below My Health", "Swing Arm");
        }

        @Override
        public void onDisable() {
            target = null;
            waited = 0;
            delay = 0;
        }

        private Targets.Filter filter() {
            Targets.Filter f = new Targets.Filter();
            f.range = range.value;
            f.players = players.on();
            f.mobs = mobs.on();
            f.walls = walls.on();
            f.fov = fov.value;
            f.invisible = invisible.on();
            f.teammates = teammates.on();
            f.npcs = !npcs.on();
            f.sort = priority.asInt();
            return f;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null || !p.isAlive()) return;
            if (onlyWeapon.on() && !Combat.holdingWeapon(p) && !Features.isOn("autoweapon")) return;
            if (pauseUse.on() && p.isUsingItem()) return;
            if (holdOnly.on() && !c.options.keyAttack.isDown()) return;
            if (stopLow.asInt() > 0 && p.getHealth() <= stopLow.asInt()) return;

            Targets.Filter f = filter();
            if (target == null || targetMode.asInt() == 1 || !Targets.accepts(p, target, f)) {
                target = Targets.pick(c, f);
            }
            if (target == null) {
                waited = 0;
                return;
            }
            LivingEntity t = target;

            if (rotate.asInt() != 0) {
                float step = rotate.asInt() == 2 ? 360f : (float) rotSpeed.value;
                Targets.turn(p, Targets.aimPoint(p, t, aimPart.asInt()), step, true);
            }

            if (p.getAttackStrengthScale(0f) < minCharge.value / 100.0) return;
            if (delay > 0) {
                delay--;
                return;
            }
            if (crit.asInt() == 1 && !critReady(p)) {
                waited++;
                if (waited < critWait.asInt()) return;
            }
            waited = 0;

            boolean swapped = shield.on() && shieldBreakSwap(p, t);
            Combat.attack(c, t, !swapped);
            if (multi.on()) {
                int hits = 1;
                for (LivingEntity o : c.level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range.value))) {
                    if (hits >= maxTargets.asInt()) break;
                    if (o == t || !Targets.accepts(p, o, f)) continue;
                    c.gameMode.attack(p, o);
                    hits++;
                }
            }
            if (multi.on() && swing.on()) p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            delay = extraDelay.asInt();
        }
    }

    public static class TriggerBot extends Feature {
        private final Setting players = bool("Players", true);
        private final Setting mobs = bool("Mobs", false);
        private final Setting range = num("Range", 3.2, 2.0, 6.0, 0.1);
        private final Setting minCharge = num("Min Charge %", 100, 30, 100, 5);
        private final Setting reaction = num("Reaction Delay (ticks)", 0, 0, 10, 1);
        private final Setting crit = mode("Criticals", 0, "Off", "Wait For Fall");
        private final Setting critWait = num("Crit Wait (ticks)", 14, 2, 30, 1);
        private final Setting onlyWeapon = bool("Only With Weapon", true);
        private final Setting shield = bool("Shield Break (axe)", true);
        private final Setting teammates = bool("Ignore Teammates", true);
        private final Setting pauseUse = bool("Pause While Eating", true);

        private LivingEntity last;
        private int seen;
        private int waited;

        public TriggerBot() {
            super("TriggerBot", Category.COMBAT, "Attacks whatever your crosshair is on, with reaction delay, crit waiting and shield breaking.");
            groupOf("Targeting", "Players", "Mobs", "Range", "Ignore Teammates");
            groupOf("Timing", "Min Charge %", "Reaction Delay (ticks)", "Criticals", "Crit Wait (ticks)");
            groupOf("Extras", "Only With Weapon", "Shield Break (axe)", "Pause While Eating");
        }

        @Override
        public void onDisable() {
            last = null;
            seen = 0;
            waited = 0;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null) return;
            if (onlyWeapon.on() && !Combat.holdingWeapon(p) && !Features.isOn("autoweapon")) return;
            if (pauseUse.on() && p.isUsingItem()) return;

            LivingEntity t = null;
            if (c.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity e
                    && Targets.valid(p, e, range.value, players.on(), mobs.on())
                    && !(teammates.on() && p.isAlliedTo(e))) {
                t = e;
            }
            if (t == null) {
                last = null;
                seen = 0;
                waited = 0;
                return;
            }
            if (t != last) {
                last = t;
                seen = 0;
            }
            seen++;
            if (seen <= reaction.asInt()) return;
            if (p.getAttackStrengthScale(0f) < minCharge.value / 100.0) return;
            if (crit.asInt() == 1 && !critReady(p)) {
                waited++;
                if (waited < critWait.asInt()) return;
            }
            waited = 0;
            boolean swapped = shield.on() && shieldBreakSwap(p, t);
            Combat.attack(c, t, !swapped);
        }
    }

    public static class AimAssist extends Feature {
        private final Setting range = num("Range", 5.0, 2.0, 8.0, 0.5);
        private final Setting fov = num("FOV", 90, 20, 360, 10);
        private final Setting speed = num("Max Speed (deg/tick)", 8.0, 1.0, 40.0, 1.0);
        private final Setting smooth = num("Smoothing %", 35, 5, 100, 5);
        private final Setting part = mode("Aim At", 2, "Chest", "Head", "Closest");
        private final Setting vertical = bool("Vertical", true);
        private final Setting players = bool("Players", true);
        private final Setting mobs = bool("Mobs", false);
        private final Setting walls = bool("Through Walls", false);
        private final Setting onlyAttack = bool("Only While Attacking", true);
        private final Setting onlyWeapon = bool("Only With Weapon", false);
        private final Setting deadzone = num("Deadzone (deg)", 1.0, 0.0, 10.0, 0.5);

        public AimAssist() {
            super("AimAssist", Category.COMBAT, "Pulls your aim toward the target with smoothing, FOV limit and speed cap.");
            groupOf("Targeting", "Range", "FOV", "Players", "Mobs", "Through Walls", "Aim At");
            groupOf("Feel", "Max Speed (deg/tick)", "Smoothing %", "Vertical", "Deadzone (deg)");
            groupOf("Conditions", "Only While Attacking", "Only With Weapon");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null) return;
            if (onlyAttack.on() && !c.options.keyAttack.isDown()) return;
            if (onlyWeapon.on() && !Combat.holdingWeapon(p)) return;

            Targets.Filter f = new Targets.Filter();
            f.range = range.value;
            f.players = players.on();
            f.mobs = mobs.on();
            f.walls = walls.on();
            f.fov = fov.value;
            f.sort = 3;
            LivingEntity t = Targets.pick(c, f);
            if (t == null) return;

            Vec3 aim = Targets.aimPoint(p, t, part.asInt());
            float dYaw = Mth.wrapDegrees(Targets.yawTo(p, aim) - p.getYRot());
            float dPitch = Targets.pitchTo(p, aim) - p.getXRot();
            if (Math.abs(dYaw) < deadzone.value && Math.abs(dPitch) < deadzone.value) return;

            float k = (float) (smooth.value / 100.0);
            float max = (float) speed.value;
            p.setYRot(p.getYRot() + Mth.clamp(dYaw * k, -max, max));
            if (vertical.on()) p.setXRot(Mth.clamp(p.getXRot() + Mth.clamp(dPitch * k, -max, max), -90f, 90f));
        }
    }

    public static class AutoTotem extends Feature {
        private final Setting delay = num("Delay (ticks)", 2, 1, 20, 1);
        private final Setting keepAlways = bool("Keep Totem Always", true);
        private final Setting minHealth = num("Min Health", 10, 1, 20, 1);
        private final Setting fallSafety = bool("Fall Safety", true);
        private final Setting instant = bool("Instant Refill After Pop", true);
        private final Setting idle = mode("Idle Offhand", 0, "None", "Shield", "Golden Apple", "Crystal");
        private boolean hadTotem;

        public AutoTotem() {
            super("AutoTotem", Category.COMBAT, "Keeps a Totem of Undying in your off hand and refills it the moment one pops.");
            groupOf("Totem", "Delay (ticks)", "Keep Totem Always", "Min Health", "Fall Safety", "Instant Refill After Pop");
            groupOf("Idle Item", "Idle Offhand");
        }

        private static boolean swapIn(Minecraft c, LocalPlayer p, Item a, Item b) {
            Inventory inv = p.getInventory();
            for (int i = 0; i < 36; i++) {
                ItemStack st = inv.getItem(i);
                if (st.is(a) || (b != null && st.is(b))) {
                    int menuSlot = i < 9 ? i + 36 : i;
                    c.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, menuSlot, 40, ClickType.SWAP, p);
                    return true;
                }
            }
            return false;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null) return;
            boolean has = p.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
            boolean popped = hadTotem && !has;
            hadTotem = has;
            if (!(popped && instant.on()) && p.tickCount % delay.asInt() != 0) return;

            double hp = p.getHealth() + p.getAbsorptionAmount();
            boolean danger = keepAlways.on() || hp <= minHealth.value
                    || (fallSafety.on() && !p.isFallFlying() && p.fallDistance - 3.0 >= hp);
            if (danger) {
                if (!has) swapIn(c, p, Items.TOTEM_OF_UNDYING, null);
                return;
            }
            Item want = switch (idle.asInt()) {
                case 1 -> Items.SHIELD;
                case 2 -> Items.GOLDEN_APPLE;
                case 3 -> Items.END_CRYSTAL;
                default -> null;
            };
            if (want == null || p.getOffhandItem().is(want)) return;
            swapIn(c, p, want, want == Items.GOLDEN_APPLE ? Items.ENCHANTED_GOLDEN_APPLE : null);
        }
    }
}
