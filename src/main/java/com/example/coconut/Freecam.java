package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Detached camera. Your character stays where it is.
 *
 * Why the old one was hard to use: it moved the camera once per tick (20 times a second) and its key handling cleared your
 * movement keys so they only registered for a moment. This version reads the keys properly, moves and turns the camera
 * every frame with acceleration and deceleration, and lets you tune speed, boost, smoothing, sensitivity and collision.
 * Your character's own view direction is frozen while Freecam is on, so it does not spin around when you leave.
 */
public class Freecam extends Feature {
    private final Setting speed = num("Speed", 1.0, 0.2, 5.0, 0.2);
    private final Setting vSpeed = num("Vertical Speed", 1.0, 0.2, 3.0, 0.1);
    private final Setting boost = bool("Sprint Boost", true);
    private final Setting boostMul = num("Boost Multiplier", 2.5, 1.0, 6.0, 0.25);
    private final Setting accel = num("Acceleration", 10, 1, 40, 1);
    private final Setting decel = num("Deceleration", 14, 1, 40, 1);
    private final Setting smoothing = num("Camera Smoothing", 0.0, 0.0, 0.95, 0.05);
    private final Setting sens = num("Mouse Sensitivity", 1.0, 0.1, 3.0, 0.1);
    private final Setting collision = bool("Collide With Blocks", false);
    private final Setting hold = bool("Freeze Character", true);

    private Marker cam;
    private double x, y, z, vx, vy, vz;
    private float camYaw, camPitch, tgtYaw, tgtPitch;
    private float savedYaw, savedPitch;
    private long lastNs;
    private boolean fwd, back, left, right, up, down, sprint;
    private boolean zeroed;
    private boolean fwdD, backD, leftD, rightD, upD, downD, sprintD;

    public Freecam() {
        super("Freecam", Category.RENDER, "Fly a smooth detached camera. Your character stays put. Uses your normal movement keys.");
    }

    private void start(Minecraft c, LocalPlayer p) {
        cam = new Marker(EntityType.MARKER, c.level);
        x = p.getX();
        y = p.getEyeY();
        z = p.getZ();
        vx = vy = vz = 0;
        savedYaw = p.getYRot();
        savedPitch = p.getXRot();
        camYaw = tgtYaw = savedYaw;
        camPitch = tgtPitch = savedPitch;
        lastNs = System.nanoTime();
        cam.setPos(x, y, z);
        cam.setYRot(camYaw);
        cam.setXRot(camPitch);
        cam.setOldPosAndRot();
        c.setCameraEntity(cam);
    }

    @Override
    public void onPreTick(Minecraft c) {
        LocalPlayer p = c.player;
        if (cam == null || cam.level() != c.level) start(c, p);
        else if (c.getCameraEntity() != cam) c.setCameraEntity(cam);

        // Read the real key state, then hide the keys from the character for this tick only.
        fwdD = c.options.keyUp.isDown();
        backD = c.options.keyDown.isDown();
        leftD = c.options.keyLeft.isDown();
        rightD = c.options.keyRight.isDown();
        upD = c.options.keyJump.isDown();
        downD = c.options.keyShift.isDown();
        sprintD = c.options.keySprint.isDown();
        fwd = fwdD;
        back = backD;
        left = leftD;
        right = rightD;
        up = upD;
        down = downD;
        sprint = sprintD;
        if (hold.on()) {
            c.options.keyUp.setDown(false);
            c.options.keyDown.setDown(false);
            c.options.keyLeft.setDown(false);
            c.options.keyRight.setDown(false);
            c.options.keyJump.setDown(false);
            c.options.keyShift.setDown(false);
            c.options.keySprint.setDown(false);
            zeroed = true;
        }
    }

    @Override
    public void onTick(Minecraft c) {
        restoreKeys(c);
    }

    private void restoreKeys(Minecraft c) {
        if (!zeroed) return;
        zeroed = false;
        c.options.keyUp.setDown(fwdD);
        c.options.keyDown.setDown(backD);
        c.options.keyLeft.setDown(leftD);
        c.options.keyRight.setDown(rightD);
        c.options.keyJump.setDown(upD);
        c.options.keyShift.setDown(downD);
        c.options.keySprint.setDown(sprintD);
    }

    /** Runs every frame: turns and moves the camera smoothly. */
    @Override
    public void onRender(Minecraft c) {
        LocalPlayer p = c.player;
        if (cam == null || p == null) return;
        long now = System.nanoTime();
        float dt = Mth.clamp((now - lastNs) / 1.0e9f, 0f, 0.1f);
        lastNs = now;

        // Mouse turns the camera, not the character.
        float dyaw = Mth.wrapDegrees(p.getYRot() - savedYaw);
        float dpitch = p.getXRot() - savedPitch;
        tgtYaw += dyaw * (float) sens.value;
        tgtPitch = Mth.clamp(tgtPitch + dpitch * (float) sens.value, -90f, 90f);
        p.setYRot(savedYaw);
        p.setXRot(savedPitch);

        double sm = smoothing.value;
        float a = sm <= 0 ? 1f : 1f - (float) Math.pow(sm, dt * 60.0);
        camYaw += Mth.wrapDegrees(tgtYaw - camYaw) * a;
        camPitch += (tgtPitch - camPitch) * a;

        Vec3 look = Vec3.directionFromRotation(camPitch, camYaw);
        Vec3 side = Vec3.directionFromRotation(0f, camYaw + 90f);
        double f = (fwd ? 1 : 0) - (back ? 1 : 0);
        double s = (right ? 1 : 0) - (left ? 1 : 0);
        double wx = look.x * f + side.x * s;
        double wy = look.y * f;
        double wz = look.z * f + side.z * s;
        double len = Math.sqrt(wx * wx + wy * wy + wz * wz);
        if (len > 1.0) {
            wx /= len;
            wy /= len;
            wz /= len;
        }
        double base = speed.value * 10.0 * (boost.on() && sprint ? boostMul.value : 1.0);
        double tx = wx * base;
        double ty = wy * base + ((up ? 1 : 0) - (down ? 1 : 0)) * base * vSpeed.value;
        double tz = wz * base;

        boolean input = fwd || back || left || right || up || down;
        double k = input ? accel.value : decel.value;
        double lerp = 1.0 - Math.exp(-k * dt);
        vx += (tx - vx) * lerp;
        vy += (ty - vy) * lerp;
        vz += (tz - vz) * lerp;

        double nx = x + vx * dt;
        double ny = y + vy * dt;
        double nz = z + vz * dt;
        if (collision.on()) {
            double h = 0.2;
            if (!free(c, nx, y, z, h)) {
                nx = x;
                vx = 0;
            }
            if (!free(c, nx, ny, z, h)) {
                ny = y;
                vy = 0;
            }
            if (!free(c, nx, ny, nz, h)) {
                nz = z;
                vz = 0;
            }
        }
        x = nx;
        y = ny;
        z = nz;

        cam.setPos(x, y, z);
        cam.setYRot(camYaw);
        cam.setXRot(camPitch);
        cam.setOldPosAndRot();
    }

    private static boolean free(Minecraft c, double x, double y, double z, double h) {
        return c.level.noCollision(new AABB(x - h, y - h, z - h, x + h, y + h, z + h));
    }

    @Override
    public void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        restoreKeys(mc);
        if (mc.player != null) {
            mc.player.setYRot(savedYaw);
            mc.player.setXRot(savedPitch);
            mc.setCameraEntity(mc.player);
        }
        cam = null;
        vx = vy = vz = 0;
    }
}
