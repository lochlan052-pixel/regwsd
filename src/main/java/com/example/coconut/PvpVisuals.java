package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** PvP feedback modules: damage numbers, target highlight, middle click friends. */
public final class PvpVisuals {
    private PvpVisuals() {
    }

    public static class DamageIndicators extends Feature {
        private final Setting range = num("Range", 32, 8, 96, 4);
        private final Setting mine = bool("My Damage", true);
        private final Setting heals = bool("Show Healing", false);
        private final Setting size = num("Size", 1.0, 0.6, 2.0, 0.1);
        private final Setting life = num("Lifetime (s)", 1.2, 0.5, 4.0, 0.1);
        private final Setting hearts = bool("Show In Hearts", false);

        private record Pop(Vec3 pos, float amount, long born) {
        }

        private final Map<UUID, Float> last = new HashMap<>();
        private final List<Pop> pops = new ArrayList<>();

        public DamageIndicators() {
            super("DamageIndicators", Category.COMBAT, "Floating numbers above players when they take damage.");
            groupOf("Show", "Range", "My Damage", "Show Healing", "Show In Hearts");
            groupOf("Look", "Size", "Lifetime (s)");
        }

        @Override
        public void onDisable() {
            last.clear();
            pops.clear();
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.level == null) return;
            Map<UUID, Float> now = new HashMap<>();
            for (Player e : c.level.players()) {
                if (e == p && !mine.on()) continue;
                float hp = e.getHealth() + e.getAbsorptionAmount();
                Float before = last.get(e.getUUID());
                now.put(e.getUUID(), hp);
                if (before == null || p.distanceTo(e) > range.value) continue;
                float diff = hp - before;
                if (Math.abs(diff) < 0.5f || (diff > 0 && !heals.on())) continue;
                pops.add(new Pop(e.position().add((Math.random() - 0.5) * 0.6, e.getBbHeight() + 0.2, (Math.random() - 0.5) * 0.6), diff, System.currentTimeMillis()));
            }
            last.clear();
            last.putAll(now);
            while (pops.size() > 40) pops.remove(0);
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            long now = System.currentTimeMillis();
            long lifeMs = (long) (life.value * 1000);
            Iterator<Pop> it = pops.iterator();
            while (it.hasNext()) {
                Pop pop = it.next();
                long age = now - pop.born();
                if (age > lifeMs) {
                    it.remove();
                    continue;
                }
                float k = age / (float) lifeMs;
                Vec3 at = pop.pos().add(0, k * 0.9, 0);
                float amt = Math.abs(pop.amount());
                String t = (pop.amount() < 0 ? "-" : "+") + (hearts.on() ? String.format("%.1f", amt / 2f) + "\u2665" : String.format("%.1f", amt));
                int alpha = (int) (255 * (1f - k * k));
                int rgb = pop.amount() < 0 ? 0xFF4D4D : 0x4DFF88;
                Proj.label(g, c, at, t, (Math.max(40, alpha) << 24) | rgb, (float) size.value);
            }
        }
    }

    public static class TargetESP extends Feature {
        private final Setting range = num("Range", 12, 3, 40, 1);
        private final Setting source = mode("Target", 0, "Closest To Crosshair", "Nearest", "Lowest Health");
        private final Setting fill = num("Fill", 0.25, 0.0, 0.7, 0.05);
        private final Setting thick = num("Outline Thickness", 2.0, 1.0, 4.0, 0.5);
        private final Setting healthColour = bool("Colour By Health", true);
        private final Setting pulse = bool("Pulse", true);
        private final Setting tracer = bool("Tracer", false);
        private final Setting walls = bool("Through Walls", true);

        public TargetESP() {
            super("TargetESP", Category.COMBAT, "Highlights the player you are fighting. Green when healthy, red when low.");
            groupOf("Target", "Range", "Target", "Through Walls");
            groupOf("Look", "Fill", "Outline Thickness", "Colour By Health", "Pulse", "Tracer");
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onRender(Minecraft c) {
            LocalPlayer p = c.player;
            if (p == null || c.level == null) return;
            Targets.Filter f = new Targets.Filter();
            f.range = range.value;
            f.mobs = false;
            f.walls = walls.on();
            f.sort = source.asInt() == 0 ? 3 : source.asInt() == 2 ? 1 : 0;
            LivingEntity t = null;
            if (c.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity le && Targets.accepts(p, le, f)) t = le;
            if (t == null) t = Targets.pick(c, f);
            if (t == null) return;

            float hp = Math.max(0f, Math.min(1f, t.getHealth() / Math.max(1f, t.getMaxHealth())));
            float r = 1f - hp;
            float gr = hp;
            float b = 0.2f;
            if (!healthColour.on()) {
                r = 0.7f;
                gr = 0.4f;
                b = 1f;
            }
            float pul = pulse.on() ? 0.75f + 0.25f * (float) Math.sin(System.currentTimeMillis() / 160.0) : 1f;
            AABB bb = Draw.lerped(t).inflate(0.05);
            if (fill.value > 0) Draw.box(bb, new float[]{r, gr, b}, (float) fill.value * pul);
            Draw.outline(bb, new float[]{r, gr, b}, 1f, (float) thick.value);
            if (tracer.on()) {
                Vec3 from = p.getEyePosition().add(p.getLookAngle().scale(0.6));
                Draw.line(from, bb.getCenter(), r, gr, b, 0.8f);
            }
        }
    }

    public static class MiddleClickFriend extends Feature {
        private boolean was;

        public MiddleClickFriend() {
            super("MiddleClickFriend", Category.COMBAT, "Middle click a player to add or remove them as a friend. Friends are skipped by KillAura, TriggerBot and the others, and shown green.");
        }

        @Override
        public void onTick(Minecraft c) {
            boolean down = c.options.keyPickItem.isDown();
            boolean click = down && !was;
            was = down;
            if (!click || c.screen != null) return;
            if (c.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Player other && other != c.player) {
                String name = other.getName().getString();
                var cfg = CoconutClient.CONFIG;
                if (cfg.friends.removeIf(f -> f.equalsIgnoreCase(name))) {
                    Notifications.push("Friends", name + " removed", 0xFFFF4D6D);
                } else {
                    cfg.friends.add(name);
                    Notifications.push("Friends", name + " added", 0xFF3DDC97);
                }
                cfg.save();
            }
        }
    }
}
