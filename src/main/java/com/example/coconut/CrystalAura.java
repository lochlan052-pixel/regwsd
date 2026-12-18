package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Places end crystals on obsidian/bedrock and breaks them, choosing spots by estimated damage.
 *
 * What was wrong before: it never looked at damage (it could blow you up), it demanded two free
 * air blocks (real placement only needs one), it used one shared delay for placing and breaking,
 * ignored your real reach, and always picked the closest player instead of a sensible target.
 *
 * Damage is an ESTIMATE: vanilla explosion formula with line-of-sight exposure, difficulty and armor.
 * It ignores enchantments, potion effects and shields, so real damage can be lower than shown.
 */
public class CrystalAura extends Feature {
    private final Setting targetRange = num("Target Range", 8, 3, 12, 1);
    private final Setting priority = mode("Target Priority", 0, "Closest", "Lowest Health");
    private final Setting place = bool("Place", true);
    private final Setting breakC = bool("Break", true);
    private final Setting placeRange = num("Place Range", 4.5, 1.0, 6.0, 0.5);
    private final Setting breakRange = num("Break Range", 3.0, 1.0, 6.0, 0.5);
    private final Setting placeDelay = num("Place Delay (ticks)", 2, 0, 10, 1);
    private final Setting breakDelay = num("Break Delay (ticks)", 1, 0, 10, 1);
    private final Setting minDamage = num("Min Target Damage", 4, 1, 36, 1);
    private final Setting maxSelf = num("Max Self Damage", 6, 0, 36, 1);
    private final Setting antiSuicide = bool("Anti Suicide", true);
    private final Setting smartBreak = bool("Smart Break", true);
    private final Setting autoSwitch = bool("Auto Switch To Crystals", true);
    private final Setting switchBack = bool("Switch Back", false);
    private final Setting rotate = bool("Rotate Toward Action", false);
    private final Setting swing = bool("Swing Arm", true);
    private final Setting pauseEat = bool("Pause While Eating", true);

    private int placeTimer;
    private int breakTimer;

    public CrystalAura() {
        super("CrystalAura", Category.COMBAT, "Places and breaks end crystals by estimated damage to the target and to you.");
        groupOf("Targeting", "Target Range", "Target Priority");
        groupOf("Actions", "Place", "Break", "Place Range", "Break Range", "Place Delay (ticks)", "Break Delay (ticks)");
        groupOf("Safety", "Min Target Damage", "Max Self Damage", "Anti Suicide", "Smart Break");
        groupOf("Items", "Auto Switch To Crystals", "Switch Back", "Rotate Toward Action", "Swing Arm", "Pause While Eating");
    }

    @Override
    public void onDisable() {
        placeTimer = 0;
        breakTimer = 0;
    }

    private LivingEntity pickTarget(Minecraft c, LocalPlayer p) {
        LivingEntity best = null;
        double bestKey = Double.MAX_VALUE;
        AABB box = p.getBoundingBox().inflate(targetRange.value);
        for (LivingEntity e : c.level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (!Targets.valid(p, e, targetRange.value, true, false)) continue;
            double key = priority.asInt() == 1 ? e.getHealth() + e.getAbsorptionAmount() : p.distanceToSqr(e);
            if (key < bestKey) {
                bestKey = key;
                best = e;
            }
        }
        return best;
    }

    /** Fraction (0..1) of sample points on the entity that the explosion can "see". */
    private double exposure(Minecraft c, LivingEntity e, Vec3 center) {
        AABB bb = e.getBoundingBox();
        double mx = (bb.minX + bb.maxX) / 2;
        double mz = (bb.minZ + bb.maxZ) / 2;
        double my = (bb.minY + bb.maxY) / 2;
        double[][] pts = {
                {mx, bb.minY + 0.1, mz}, {mx, my, mz}, {mx, bb.maxY - 0.1, mz},
                {bb.minX + 0.05, my, bb.minZ + 0.05}, {bb.maxX - 0.05, my, bb.minZ + 0.05},
                {bb.minX + 0.05, my, bb.maxZ - 0.05}, {bb.maxX - 0.05, my, bb.maxZ - 0.05}};
        int seen = 0;
        for (double[] pt : pts) {
            ClipContext ctx = new ClipContext(center, new Vec3(pt[0], pt[1], pt[2]), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e);
            if (c.level.clip(ctx).getType() == HitResult.Type.MISS) seen++;
        }
        return seen / (double) pts.length;
    }

    /** Estimated damage an explosion of a crystal at 'center' does to 'e'. */
    private double damage(Minecraft c, LivingEntity e, Vec3 center, boolean exact) {
        double d = e.position().distanceTo(center) / 12.0;
        if (d > 1.0) return 0;
        double expo = exact ? exposure(c, e, center) : 1.0;
        double impact = (1.0 - d) * expo;
        double dmg = (impact * impact + impact) / 2.0 * 7.0 * 12.0 + 1.0;
        dmg = Math.floor(dmg);
        if (e instanceof Player) {
            switch (c.level.getDifficulty()) {
                case PEACEFUL -> dmg = 0;
                case EASY -> dmg = Math.min(dmg / 2.0 + 1.0, dmg);
                case HARD -> dmg = dmg * 1.5;
                default -> {
                }
            }
        }
        double armor = e.getArmorValue();
        double tough = e.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        double red = Math.min(20.0, Math.max(armor / 5.0, armor - dmg / (2.0 + tough / 4.0)));
        return dmg * (1.0 - red / 25.0);
    }

    private void face(LocalPlayer p, Vec3 target) {
        Vec3 eye = p.getEyePosition();
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double flat = Math.sqrt(dx * dx + dz * dz);
        p.setYRot(Mth.wrapDegrees((float) (Mth.atan2(dz, dx) * 57.29577951308232) - 90f));
        p.setXRot(Mth.clamp((float) -(Mth.atan2(dy, flat) * 57.29577951308232), -90f, 90f));
    }

    @Override
    public void onTick(Minecraft c) {
        LocalPlayer p = c.player;
        if (p == null || c.level == null || c.gameMode == null || c.screen != null) return;
        if (pauseEat.on() && p.isUsingItem() && !p.getUseItem().is(Items.END_CRYSTAL)) return;
        if (placeTimer > 0) placeTimer--;
        if (breakTimer > 0) breakTimer--;
        boolean wantBreak = breakC.on() && breakTimer <= 0;
        boolean wantPlace = place.on() && placeTimer <= 0;
        if (!wantBreak && !wantPlace) return;

        LivingEntity t = pickTarget(c, p);
        if (t == null) return;

        double breakR = Math.min(breakRange.value, p.entityInteractionRange());
        double placeR = Math.min(placeRange.value, p.blockInteractionRange());
        double selfHp = p.getHealth() + p.getAbsorptionAmount();
        double maxSelfD = maxSelf.value;
        double minD = minDamage.value;
        Vec3 eye = p.getEyePosition();

        // ---- break
        if (wantBreak) {
            EndCrystal best = null;
            double bestScore = -Double.MAX_VALUE;
            for (EndCrystal e : c.level.getEntitiesOfClass(EndCrystal.class, p.getBoundingBox().inflate(breakR + 1.0))) {
                if (!e.isAlive() || e.getBoundingBox().distanceToSqr(eye) > breakR * breakR) continue;
                Vec3 pos = e.position();
                double self = damage(c, p, pos, true);
                if (self > maxSelfD || (antiSuicide.on() && self >= selfHp - 1.0)) continue;
                double td = damage(c, t, pos, true);
                if (smartBreak.on() && td < minD) continue;
                double score = td - self * 0.5;
                if (score > bestScore) {
                    bestScore = score;
                    best = e;
                }
            }
            if (best != null) {
                if (rotate.on()) face(p, best.position().add(0, 0.5, 0));
                c.gameMode.attack(p, best);
                if (swing.on()) p.swing(InteractionHand.MAIN_HAND);
                breakTimer = breakDelay.asInt();
            }
        }

        // ---- place
        if (!wantPlace) return;
        InteractionHand hand = null;
        int prevSlot = -1;
        Inventory inv = p.getInventory();
        if (p.getMainHandItem().is(Items.END_CRYSTAL)) hand = InteractionHand.MAIN_HAND;
        else if (p.getOffhandItem().is(Items.END_CRYSTAL)) hand = InteractionHand.OFF_HAND;
        else if (autoSwitch.on()) {
            for (int i = 0; i < 9; i++) {
                if (inv.getItem(i).is(Items.END_CRYSTAL)) {
                    prevSlot = inv.getSelectedSlot();
                    inv.setSelectedSlot(i);
                    hand = InteractionHand.MAIN_HAND;
                    break;
                }
            }
        }
        if (hand == null) return;

        int r = (int) Math.ceil(placeR);
        BlockPos base = p.blockPosition();
        BlockPos bestPos = null;
        double bestScore = -Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-r, -r, -r), base.offset(r, r, r))) {
            BlockState st = c.level.getBlockState(pos);
            if (!st.is(Blocks.OBSIDIAN) && !st.is(Blocks.BEDROCK)) continue;
            BlockPos above = pos.above();
            if (!c.level.getBlockState(above).isAir()) continue;
            Vec3 face = new Vec3(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
            if (eye.distanceToSqr(face) > placeR * placeR) continue;
            // cheap upper bound first (no line-of-sight checks), exact numbers only for real candidates
            if (damage(c, t, face, false) < minD) continue;
            if (!c.level.getEntities((Entity) null, new AABB(above.getX(), above.getY(), above.getZ(),
                    above.getX() + 1.0, above.getY() + 2.0, above.getZ() + 1.0)).isEmpty()) continue;
            double self = damage(c, p, face, damage(c, p, face, false) > maxSelfD);
            if (self > maxSelfD || (antiSuicide.on() && self >= selfHp - 1.0)) continue;
            double td = damage(c, t, face, true);
            if (td < minD) continue;
            double score = td - self * 0.5;
            if (score > bestScore) {
                bestScore = score;
                bestPos = pos.immutable();
            }
        }

        if (bestPos != null) {
            Vec3 hitVec = new Vec3(bestPos.getX() + 0.5, bestPos.getY() + 1.0, bestPos.getZ() + 0.5);
            if (rotate.on()) face(p, hitVec);
            c.gameMode.useItemOn(p, hand, new BlockHitResult(hitVec, Direction.UP, bestPos, false));
            if (swing.on()) p.swing(hand);
            placeTimer = placeDelay.asInt();
        }
        if (prevSlot >= 0 && switchBack.on()) inv.setSelectedSlot(prevSlot);
    }
}
