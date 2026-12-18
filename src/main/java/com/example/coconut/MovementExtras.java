package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class MovementExtras {
    private MovementExtras() {
    }

    private static boolean moving(Minecraft c) {
        return c.options.keyUp.isDown() || c.options.keyDown.isDown()
                || c.options.keyLeft.isDown() || c.options.keyRight.isDown();
    }

    public static class NoSlow extends Feature {
        private final Setting speed = num("Speed", 0.13, 0.08, 0.25, 0.01);

        public NoSlow() {
            super("NoSlow", Category.MOVEMENT, "Keeps you moving fast while eating or using items.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (!p.isUsingItem() || !p.onGround() || !moving(c)) return;
            Vec3 v = p.getDeltaMovement();
            double h = Math.hypot(v.x, v.z);
            if (h > 0.001 && h < speed.value) {
                double s = speed.value / h;
                p.setDeltaMovement(v.x * s, v.y, v.z * s);
            }
        }
    }

    public static class HighJump extends Feature {
        private final Setting mult = num("Multiplier", 1.8, 1.0, 4.0, 0.1);

        public HighJump() {
            super("HighJump", Category.MOVEMENT, "Jump higher.");
        }

        @Override
        public void onTick(Minecraft c) {
            AttributeInstance a = c.player.getAttribute(Attributes.JUMP_STRENGTH);
            double target = 0.42 * mult.value;
            if (a != null && Math.abs(a.getBaseValue() - target) > 0.0005) a.setBaseValue(target);
        }

        @Override
        public void onDisable() {
            LocalPlayer p = Minecraft.getInstance().player;
            if (p == null) return;
            AttributeInstance a = p.getAttribute(Attributes.JUMP_STRENGTH);
            if (a != null) a.setBaseValue(0.42);
        }
    }

    public static class LongJump extends Feature {
        private final Setting boost = num("Boost", 1.6, 1.1, 3.0, 0.1);
        private boolean wasGround;

        public LongJump() {
            super("LongJump", Category.MOVEMENT, "Launches you further forward when you jump.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            Vec3 v = p.getDeltaMovement();
            if (wasGround && !p.onGround() && v.y > 0 && moving(c)) {
                p.setDeltaMovement(v.x * boost.value, v.y, v.z * boost.value);
            }
            wasGround = p.onGround();
        }
    }

    public static class SafeWalk extends Feature {
        public SafeWalk() {
            super("SafeWalk", Category.MOVEMENT, "Stops you from walking off block edges.");
            num("Look Ahead", 3.0, 1.0, 6.0, 0.5);
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (!p.onGround() || p.getAbilities().flying) return;
            double look = s("Look Ahead").value;
            Vec3 v = p.getDeltaMovement();
            AABB next = p.getBoundingBox().move(v.x * look, -0.5, v.z * look);
            if (c.level.noCollision(p, next)) {
                p.setDeltaMovement(0, v.y, 0);
            }
        }
    }

    public static class Jesus extends Feature {
        private final Setting lava = bool("Lava", false);

        public Jesus() {
            super("Jesus", Category.MOVEMENT, "Walk on water (and optionally lava). Sneak to sink.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p.isShiftKeyDown() || p.getAbilities().flying) return;
            Vec3 v = p.getDeltaMovement();
            boolean inFluid = p.isInWater() || (lava.on() && p.isInLava());
            if (inFluid) {
                p.setDeltaMovement(v.x, 0.13, v.z);
                return;
            }
            BlockPos below = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
            FluidState fs = c.level.getFluidState(below);
            boolean onFluid = fs.is(FluidTags.WATER) || (lava.on() && fs.is(FluidTags.LAVA));
            if (onFluid && v.y < 0) {
                p.setDeltaMovement(v.x, 0, v.z);
                p.fallDistance = 0;
            }
        }
    }

    public static class AutoTravel extends Feature {
        private final Setting index = num("Waypoint #", 1, 1, 20, 1);
        private final Setting sprint = bool("Sprint", true);

        public AutoTravel() {
            super("AutoTravel", Category.MOVEMENT, "Walks to one of your saved waypoints (set the number in settings).");
        }

        private void stop(Minecraft c, String why) {
            if (c.player != null) c.player.displayClientMessage(Component.literal("[AutoTravel] " + why), false);
            setEnabled(false);
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            List<ModConfig.Waypoint> l = CoconutClient.CONFIG.waypoints;
            int i = index.asInt() - 1;
            if (i >= l.size()) {
                stop(c, "Waypoint " + index.asInt() + " does not exist. Press B to save one.");
                return;
            }
            ModConfig.Waypoint w = l.get(i);
            if (!w.dimension.equals(c.level.dimension().toString())) {
                stop(c, "That waypoint is in another dimension.");
                return;
            }
            double dx = w.x + 0.5 - p.getX();
            double dz = w.z + 0.5 - p.getZ();
            if (Math.sqrt(dx * dx + dz * dz) < 2.0) {
                stop(c, "Arrived at " + w.name);
                return;
            }
            p.setYRot((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0));
            c.options.keyUp.setDown(true);
            c.options.keyJump.setDown(p.horizontalCollision && p.onGround());
            if (sprint.on()) p.setSprinting(true);
        }

        @Override
        public void onDisable() {
            Minecraft c = Minecraft.getInstance();
            c.options.keyUp.setDown(false);
            c.options.keyJump.setDown(false);
        }
    }
}
