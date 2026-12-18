package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

public final class MovementFeatures {
    private MovementFeatures() {
    }

    private static boolean moving(Minecraft c) {
        return c.options.keyUp.isDown() || c.options.keyDown.isDown()
                || c.options.keyLeft.isDown() || c.options.keyRight.isDown();
    }

    public static class Sprint extends Feature {
        private final Setting omni = bool("Omni (all directions)", false);
        private final Setting minFood = num("Min Food", 7, 0, 20, 1);

        public Sprint() {
            super("Sprint", Category.MOVEMENT, "Sprints automatically while you walk forward.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            boolean moving = omni.on()
                    ? (c.options.keyUp.isDown() || c.options.keyDown.isDown() || c.options.keyLeft.isDown() || c.options.keyRight.isDown())
                    : c.options.keyUp.isDown();
            if (moving
                    && !p.isShiftKeyDown()
                    && !p.isUsingItem()
                    && !p.horizontalCollision
                    && p.getFoodData().getFoodLevel() >= minFood.asInt()) {
                p.setSprinting(true);
            }
        }
    }

    public static class Speed extends Feature {
        private final Setting max = num("Max Speed", 0.45, 0.25, 1.0, 0.05);

        public Speed() {
            super("Speed", Category.MOVEMENT, "Moves you faster on the ground.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (!p.onGround() || !moving(c) || p.isShiftKeyDown()) return;
            Vec3 v = p.getDeltaMovement();
            double h = Math.hypot(v.x, v.z);
            if (h > 0.01 && h < max.value) {
                double scale = Math.min(max.value / h, 1.15);
                p.setDeltaMovement(v.x * scale, v.y, v.z * scale);
            }
        }
    }

    public static class Flight extends Feature {
        private final Setting speed = num("Speed", 2.0, 1.0, 10.0, 0.5);

        public Flight() {
            super("Flight", Category.MOVEMENT, "Creative-style flying. The server needs allow-flight=true.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            p.getAbilities().mayfly = true;
            p.getAbilities().flying = true;
            p.getAbilities().setFlyingSpeed(0.05f * (float) speed.value);
        }

        @Override
        public void onDisable() {
            LocalPlayer p = Minecraft.getInstance().player;
            if (p == null) return;
            p.getAbilities().setFlyingSpeed(0.05f);
            if (!p.isCreative() && !p.isSpectator()) {
                p.getAbilities().mayfly = false;
                p.getAbilities().flying = false;
            }
        }
    }

    public static class Step extends Feature {
        private final Setting height = num("Height", 1.0, 0.6, 2.5, 0.1);

        public Step() {
            super("Step", Category.MOVEMENT, "Lets you walk up blocks without jumping.");
        }

        @Override
        public void onTick(Minecraft c) {
            AttributeInstance a = c.player.getAttribute(Attributes.STEP_HEIGHT);
            if (a != null && Math.abs(a.getBaseValue() - height.value) > 0.001) {
                a.setBaseValue(height.value);
            }
        }

        @Override
        public void onDisable() {
            LocalPlayer p = Minecraft.getInstance().player;
            if (p == null) return;
            AttributeInstance a = p.getAttribute(Attributes.STEP_HEIGHT);
            if (a != null) a.setBaseValue(0.6);
        }
    }

    public static class NoFall extends Feature {
        private final Setting dist = num("Fall Distance", 2.5, 1.0, 10.0, 0.5);

        public NoFall() {
            super("NoFall", Category.PLAYER, "Cancels fall damage.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p.fallDistance > dist.value && !p.isFallFlying() && p.connection != null) {
                p.connection.send(new ServerboundMovePlayerPacket.StatusOnly(true, p.horizontalCollision));
            }
        }
    }

    public static class Spider extends Feature {
        private final Setting climb = num("Climb Speed", 0.2, 0.1, 0.6, 0.05);

        public Spider() {
            super("Spider", Category.MOVEMENT, "Climb walls by walking into them.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p.horizontalCollision && c.options.keyUp.isDown()) {
                Vec3 v = p.getDeltaMovement();
                p.setDeltaMovement(v.x, climb.value, v.z);
            }
        }
    }

    public static class AutoWalk extends Feature {
        public AutoWalk() {
            super("AutoWalk", Category.MOVEMENT, "Holds the forward key for you.");
        }

        @Override
        public void onTick(Minecraft c) {
            c.options.keyUp.setDown(true);
        }

        @Override
        public void onDisable() {
            Minecraft.getInstance().options.keyUp.setDown(false);
        }
    }

    public static class DoubleJump extends Feature {
        private final Setting extra = num("Extra Jumps", 1, 1, 3, 1);
        private final Setting power = num("Power", 0.5, 0.3, 1.0, 0.05);
        private int used = 0;
        private boolean armed = false;

        public DoubleJump() {
            super("DoubleJump", Category.MOVEMENT, "Press jump again in mid-air for an extra jump.");
        }

        @Override
        public boolean defaultEnabled() {
            return true;
        }

        @Override
        public void onDisable() {
            used = 0;
            armed = false;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            boolean grounded = p.onGround() || p.onClimbable() || p.isInWater() || p.isInLava() || p.isPassenger();
            if (grounded) {
                used = 0;
                armed = false;
                return;
            }
            if (p.getAbilities().flying || p.isFallFlying() || p.isSpectator()) return;

            if (!c.options.keyJump.isDown()) {
                armed = true;
                return;
            }
            if (armed && used < extra.asInt()) {
                Vec3 v = p.getDeltaMovement();
                p.setDeltaMovement(v.x, power.value, v.z);
                p.fallDistance = 0;
                used++;
                armed = false;
                c.level.playLocalSound(p.getX(), p.getY(), p.getZ(),
                        SoundEvents.BAT_TAKEOFF, SoundSource.PLAYERS, 0.6f, 1.4f, false);
                for (int i = 0; i < 8; i++) {
                    c.level.addParticle(ParticleTypes.CLOUD,
                            p.getX() + (p.getRandom().nextDouble() - 0.5) * 0.6,
                            p.getY(),
                            p.getZ() + (p.getRandom().nextDouble() - 0.5) * 0.6,
                            0.0, -0.05, 0.0);
                }
            }
        }
    }
}
