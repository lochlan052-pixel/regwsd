package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Central attack routine so Criticals, AutoWeapon and WTap apply to every module that attacks. */
final class Combat {
    private Combat() {
    }

    static void attack(Minecraft c, Entity t) {
        attack(c, t, true);
    }

    static boolean holdingWeapon(LocalPlayer p) {
        var st = p.getMainHandItem();
        return st.is(ItemTags.SWORDS) || st.is(ItemTags.AXES) || st.is(Items.MACE) || st.is(Items.TRIDENT);
    }

    static void attack(Minecraft c, Entity t, boolean allowAutoWeapon) {
        LocalPlayer p = c.player;
        if (p == null || c.gameMode == null) return;

        Feature aw = Features.get("autoweapon");
        if (allowAutoWeapon && aw != null && aw.isEnabled()) CombatExtras.AutoWeapon.equip(p, aw);

        Feature mk = Features.get("macekill");
        if (mk != null && mk.isEnabled()) PvpExtras.MaceKill.prepare(c, p, t, mk);

        Feature cr = Features.get("criticals");
        if (cr != null && cr.isEnabled() && p.onGround() && !p.isInWater() && !p.onClimbable() && p.connection != null) {
            double h = cr.s("Height").value;
            p.connection.send(new ServerboundMovePlayerPacket.Pos(p.getX(), p.getY() + h, p.getZ(), false, false));
            p.connection.send(new ServerboundMovePlayerPacket.Pos(p.getX(), p.getY(), p.getZ(), false, false));
        }

        c.gameMode.attack(p, t);
        p.swing(InteractionHand.MAIN_HAND);

        Feature wt = Features.get("wtap");
        if (wt != null && wt.isEnabled()) CombatExtras.WTap.trigger(p);
    }
}

public final class CombatExtras {
    private CombatExtras() {
    }

    private static void setAttr(LocalPlayer p, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, double v) {
        AttributeInstance a = p.getAttribute(attr);
        if (a != null && Math.abs(a.getBaseValue() - v) > 0.0005) a.setBaseValue(v);
    }

    public static class AutoClicker extends Feature {
        private final Setting cps = num("CPS", 10, 1, 20, 1);
        private final Setting cooldown = bool("Wait Cooldown", false);
        private final Setting onlyWeapon = bool("Only With Weapon", false);
        private final Setting players = bool("Players", true);
        private final Setting mobs = bool("Mobs", true);
        private double acc;

        public AutoClicker() {
            super("AutoClicker", Category.COMBAT, "Attacks what you aim at while you hold the attack button.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null || !c.options.keyAttack.isDown()) {
                acc = 0;
                return;
            }
            if (onlyWeapon.on() && !Combat.holdingWeapon(p)) return;
            acc += cps.value / 20.0;
            if (acc < 1) return;
            if (c.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity t
                    && Targets.valid(p, t, 6.0, players.on(), mobs.on())) {
                if (cooldown.on() && p.getAttackStrengthScale(0f) < 1f) return;
                acc -= 1;
                Combat.attack(c, t);
            } else {
                acc = Math.min(acc, 1);
            }
        }
    }

    public static class Reach extends Feature {
        private final Setting entity = num("Entity Range", 4.5, 3.0, 6.0, 0.1);
        private final Setting block = num("Block Range", 5.5, 4.5, 8.0, 0.1);

        public Reach() {
            super("Reach", Category.COMBAT, "Extends how far you can hit entities and reach blocks.");
        }

        @Override
        public void onTick(Minecraft c) {
            setAttr(c.player, Attributes.ENTITY_INTERACTION_RANGE, entity.value);
            setAttr(c.player, Attributes.BLOCK_INTERACTION_RANGE, block.value);
        }

        @Override
        public void onDisable() {
            LocalPlayer p = Minecraft.getInstance().player;
            if (p == null) return;
            setAttr(p, Attributes.ENTITY_INTERACTION_RANGE, 3.0);
            setAttr(p, Attributes.BLOCK_INTERACTION_RANGE, 4.5);
        }
    }

    public static class Velocity extends Feature {
        private final Setting horizontal = num("Horizontal %", 0, 0, 100, 5);
        private final Setting vertical = num("Vertical %", 0, 0, 100, 5);
        private final Setting mode = mode("Mode", 0, "Reduce", "Jump Reset");
        private final Setting chance = num("Chance %", 100, 0, 100, 5);
        private final java.util.Random rng = new java.util.Random();
        private int lastHurt;
        private int window;

        public Velocity() {
            super("Velocity", Category.COMBAT, "Reduces the knockback you take.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p.hurtTime > lastHurt && rng.nextInt(100) < chance.asInt()) {
                if (mode.asInt() == 1) {
                    if (p.onGround()) p.jumpFromGround();
                } else {
                    window = 2;
                }
            }
            lastHurt = p.hurtTime;
            if (window > 0) {
                window--;
                double hf = Math.sqrt(horizontal.value / 100.0);
                double vf = Math.sqrt(vertical.value / 100.0);
                Vec3 v = p.getDeltaMovement();
                p.setDeltaMovement(v.x * hf, v.y * vf, v.z * hf);
            }
        }
    }

    public static class Criticals extends Feature {
        public Criticals() {
            super("Criticals", Category.COMBAT, "Turns your hits into critical hits (used by KillAura, TriggerBot, AutoClicker).");
            num("Height", 0.0625, 0.01, 0.5, 0.005);
        }

        @Override
        public void onTick(Minecraft c) {
        }
    }

    public static class HitBoxes extends Feature {
        private final Setting expand = num("Expand", 0.2, 0.0, 1.0, 0.05);
        private final Setting players = bool("Players", true);
        private final Setting mobs = bool("Mobs", false);

        public HitBoxes() {
            super("HitBoxes", Category.COMBAT, "Makes other entities easier to hit by enlarging their hit boxes.");
        }

        @Override
        public void onTick(Minecraft c) {
            for (Entity e : c.level.entitiesForRendering()) {
                if (e == c.player || !(e instanceof LivingEntity)) continue;
                boolean isPlayer = e instanceof Player;
                if ((isPlayer && !players.on()) || (!isPlayer && !mobs.on())) continue;
                double ex = expand.value;
                e.setBoundingBox(e.getDimensions(e.getPose()).makeBoundingBox(e.position()).inflate(ex, 0, ex));
            }
        }

        @Override
        public void onDisable() {
            Minecraft c = Minecraft.getInstance();
            if (c.level == null) return;
            for (Entity e : c.level.entitiesForRendering()) {
                if (e instanceof LivingEntity) e.setPos(e.getX(), e.getY(), e.getZ());
            }
        }
    }

    public static class AutoWeapon extends Feature {
        public AutoWeapon() {
            super("AutoWeapon", Category.COMBAT, "Switches to your best sword or axe when you attack.");
            mode("Prefer", 0, "Sword", "Axe");
            bool("Mace When Falling", true);
        }

        @Override
        public void onTick(Minecraft c) {
        }

        static int tier(ItemStack st) {
            String n = BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
            if (n.startsWith("netherite")) return 6;
            if (n.startsWith("diamond")) return 5;
            if (n.startsWith("iron")) return 4;
            if (n.startsWith("stone")) return 3;
            if (n.startsWith("golden")) return 2;
            if (n.startsWith("wooden")) return 1;
            return 0;
        }

        static void equip(LocalPlayer p, Feature f) {
            boolean preferAxe = f.s("Prefer").is("Axe");
            Inventory inv = p.getInventory();
            int best = -1;
            int bestScore = -1;
            for (int i = 0; i < 9; i++) {
                ItemStack st = inv.getItem(i);
                boolean sword = st.is(ItemTags.SWORDS);
                boolean axe = st.is(ItemTags.AXES);
                boolean mace = st.is(Items.MACE);
                if (!sword && !axe && !mace) continue;
                int score = tier(st) * 2 + ((sword != preferAxe) ? 1 : 0);
                if (st.is(Items.MACE)) score = f.s("Mace When Falling").on() && p.fallDistance > 1.5 ? 100 : -1;
                if (score > bestScore) {
                    bestScore = score;
                    best = i;
                }
            }
            if (best >= 0 && inv.getSelectedSlot() != best) inv.setSelectedSlot(best);
        }
    }

    public static class WTap extends Feature {
        static int pending = 0;

        public WTap() {
            super("WTap", Category.COMBAT, "Resets your sprint after each hit for extra knockback.");
            num("Tap Ticks", 2, 1, 5, 1);
        }

        static void trigger(LocalPlayer p) {
            if (p.isSprinting()) {
                p.setSprinting(false);
                Feature w = Features.get("wtap");
                pending = w == null ? 2 : w.s("Tap Ticks").asInt();
            }
        }

        @Override
        public void onTick(Minecraft c) {
            if (pending > 0) {
                pending--;
                if (pending == 0 && c.options.keyUp.isDown()) c.player.setSprinting(true);
            }
        }
    }
}
