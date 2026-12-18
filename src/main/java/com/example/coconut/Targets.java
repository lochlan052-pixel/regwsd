package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class Targets {
    private Targets() {
    }

    static boolean isFriend(Entity e) {
        String name = e.getName().getString();
        for (String f : CoconutClient.CONFIG.friends) {
            if (f.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    static boolean valid(LocalPlayer me, LivingEntity e, double range, boolean players, boolean mobs) {
        if (e == me || !e.isAlive() || e.isSpectator() || me.distanceTo(e) > range) return false;
        if (e instanceof Player) return players && !isFriend(e);
        return mobs && e instanceof Enemy;
    }

    static LivingEntity nearest(Minecraft c, double range, boolean players, boolean mobs) {
        LocalPlayer me = c.player;
        if (me == null || c.level == null) return null;
        AABB box = me.getBoundingBox().inflate(range);
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : c.level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (!valid(me, e, range, players, mobs)) continue;
            double d = me.distanceToSqr(e);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
        }
        return best;
    }

    /** Shared target filter used by the PvP modules. */
    static final class Filter {
        double range = 4.0;
        boolean players = true;
        boolean mobs = false;
        boolean walls = true;
        boolean invisible = true;
        boolean teammates = true;
        boolean npcs = true;
        double fov = 360;
        int sort = 0;
    }

    static boolean accepts(LocalPlayer me, LivingEntity e, Filter f) {
        if (!valid(me, e, f.range, f.players, f.mobs)) return false;
        if (!f.invisible && e.isInvisible()) return false;
        if (f.teammates && me.isAlliedTo(e)) return false;
        if (!f.npcs && e instanceof Player && !listed(e)) return false;
        if (f.fov < 359 && Math.abs(yawDelta(me, e.getBoundingBox().getCenter())) > f.fov / 2.0) return false;
        return f.walls || me.hasLineOfSight(e);
    }

    /** True if the player shows up in the server's player list (fake NPC players do not). */
    static boolean listed(LivingEntity e) {
        var conn = Minecraft.getInstance().getConnection();
        return conn == null || conn.getPlayerInfo(e.getUUID()) != null;
    }

    /** Best target by the chosen priority: 0 distance, 1 health, 2 armor, 3 angle. */
    static LivingEntity pick(Minecraft c, Filter f) {
        LocalPlayer me = c.player;
        if (me == null || c.level == null) return null;
        AABB box = me.getBoundingBox().inflate(f.range);
        LivingEntity best = null;
        double bestKey = Double.MAX_VALUE;
        for (LivingEntity e : c.level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (!accepts(me, e, f)) continue;
            double key = switch (f.sort) {
                case 1 -> e.getHealth() + e.getAbsorptionAmount();
                case 2 -> e.getArmorValue();
                case 3 -> Math.abs(yawDelta(me, e.getBoundingBox().getCenter()));
                default -> me.distanceToSqr(e);
            };
            if (key < bestKey) {
                bestKey = key;
                best = e;
            }
        }
        return best;
    }

    static float yawTo(LocalPlayer me, Vec3 point) {
        Vec3 eye = me.getEyePosition();
        return (float) (Math.toDegrees(Math.atan2(point.z - eye.z, point.x - eye.x)) - 90.0);
    }

    static float pitchTo(LocalPlayer me, Vec3 point) {
        Vec3 eye = me.getEyePosition();
        double dx = point.x - eye.x;
        double dz = point.z - eye.z;
        return (float) -Math.toDegrees(Math.atan2(point.y - eye.y, Math.sqrt(dx * dx + dz * dz)));
    }

    static float yawDelta(LocalPlayer me, Vec3 point) {
        return Mth.wrapDegrees(yawTo(me, point) - me.getYRot());
    }

    /** Aim point on an entity: 0 chest, 1 head, 2 whichever part the crosshair is closest to. */
    static Vec3 aimPoint(LocalPlayer me, LivingEntity e, int part) {
        Vec3 chest = e.getBoundingBox().getCenter();
        Vec3 head = e.getEyePosition();
        if (part == 1) return head;
        if (part == 2) return Math.abs(pitchTo(me, head) - me.getXRot()) < Math.abs(pitchTo(me, chest) - me.getXRot()) ? head : chest;
        return chest;
    }

    /** Turns the player's view toward a point by at most maxStep degrees (360+ = snap). */
    static void turn(LocalPlayer me, Vec3 point, float maxStep, boolean vertical) {
        float dy = Mth.wrapDegrees(yawTo(me, point) - me.getYRot());
        float dp = pitchTo(me, point) - me.getXRot();
        me.setYRot(me.getYRot() + Mth.clamp(dy, -maxStep, maxStep));
        if (vertical) me.setXRot(Mth.clamp(me.getXRot() + Mth.clamp(dp, -maxStep, maxStep), -90f, 90f));
    }
}
