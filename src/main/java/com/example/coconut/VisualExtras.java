package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class VisualExtras {
    private VisualExtras() {
    }

    public static class ItemESP extends Feature {
        private final Setting range = num("Range", 64, 8, 256, 8);
        private final Setting fill = num("Fill", 0.25, 0.0, 0.6, 0.05);
        private final Setting outline = bool("Outline", true);
        private final float[] col = {1.0f, 0.9f, 0.2f};

        public ItemESP() {
            super("ItemESP", Category.RENDER, "Boxes around dropped items, through walls.");
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onRender(Minecraft c) {
            for (Entity e : c.level.entitiesForRendering()) {
                if (!(e instanceof ItemEntity) || c.player.distanceTo(e) > range.value) continue;
                AABB bb = Draw.lerped(e);
                if (fill.value > 0) Draw.box(bb, col, (float) fill.value);
                if (outline.on()) Draw.outline(bb, col, 0.9f);
            }
        }
    }

    /** On-screen info: watermark, coordinates, FPS and list of enabled modules. */
    public static class HudFeature extends Feature {
        private final Setting x = num("X", 4, 0, 1200, 2);
        private final Setting y = num("Y", 4, 0, 700, 2);
        private final Setting watermark = bool("Watermark", true);
        private final Setting coords = bool("Coordinates", true);
        private final Setting fps = bool("FPS", true);
        private final Setting list = bool("Module List", true);
        private final Setting listSide = mode("List Side", 1, "Left", "Right");
        private final Setting color = mode("Colour", 0, "Rainbow", "Cyan", "Pink", "Gold", "White");

        public HudFeature() {
            super("HUD", Category.HUD, "On-screen info. Move it with the X / Y sliders (this is the HUD editor).");
        }

        @Override
        public boolean defaultEnabled() {
            return true;
        }

        @Override
        public void onTick(Minecraft c) {
        }

        private int col(float off) {
            return switch (color.asInt()) {
                case 1 -> 0xFF5CE1E6;
                case 2 -> 0xFFFF6FB5;
                case 3 -> 0xFFFFD166;
                case 4 -> 0xFFFFFFFF;
                default -> Gfx.rainbow(off);
            };
        }

        @Override
        public int[] hudBox() {
            return new int[]{130, 44};
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            int cx = x.asInt();
            int cy = y.asInt();
            if (watermark.on()) {
                g.drawString(c.font, "Coconut Client", cx, cy, col(0f));
                cy += 11;
            }
            if (coords.on()) {
                g.drawString(c.font, String.format("XYZ %.1f %.1f %.1f", c.player.getX(), c.player.getY(), c.player.getZ()),
                        cx, cy, 0xFFE8E8F0);
                cy += 11;
            }
            if (fps.on()) {
                g.drawString(c.font, c.getFps() + " FPS", cx, cy, 0xFFE8E8F0);
            }
            if (list.on()) {
                List<Feature> on = new ArrayList<>();
                for (Feature f : Features.ALL) {
                    if (f.isEnabled() && f != this && !(f instanceof MiscExtras.ClickGui) && f.s("Show in HUD List").on()) on.add(f);
                }
                on.sort(Comparator.comparingInt((Feature f) -> c.font.width(f.name)).reversed());
                int w = c.getWindow().getGuiScaledWidth();
                int yy = 4;
                int i = 0;
                for (Feature f : on) {
                    int tw = c.font.width(f.name);
                    int px = listSide.asInt() == 1 ? w - tw - 5 : 4;
                    if (listSide.asInt() == 0 && cy + 14 > yy) {
                        // keep the left list under the info block
                        yy = Math.max(yy, cy + 14);
                    }
                    g.fill(listSide.asInt() == 1 ? px - 2 : px - 2, yy - 1, px + tw + 2, yy + 10, 0x90000000);
                    g.fill(listSide.asInt() == 1 ? px + tw + 2 : px - 4, yy - 1,
                            listSide.asInt() == 1 ? px + tw + 4 : px - 2, yy + 10, f.category.color);
                    g.drawString(c.font, f.name, px, yy, col(i * 0.06f));
                    yy += 11;
                    i++;
                }
            }
        }
    }

    public static class Keystrokes extends Feature {
        private final Setting x = num("X", 10, 0, 1200, 2);
        private final Setting y = num("Y", 120, 0, 700, 2);
        private final Setting size = num("Key Size", 20, 14, 30, 1);

        public Keystrokes() {
            super("Keystrokes", Category.HUD, "Shows WASD, space and mouse buttons on screen.");
        }

        @Override
        public void onTick(Minecraft c) {
        }

        private void key(GuiGraphics g, Minecraft c, int px, int py, int w, int h, String label, boolean down) {
            g.fill(px, py, px + w, py + h, down ? 0xCCFFFFFF : 0x90000000);
            int tw = c.font.width(label);
            g.drawString(c.font, label, px + (w - tw) / 2, py + (h - 8) / 2, down ? 0xFF000000 : 0xFFFFFFFF);
        }

        @Override
        public int[] hudBox() {
            int k = size.asInt(); return new int[]{k * 3 + 4, k * 3 + k / 2 + 10};
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            int s = size.asInt();
            int gap = 2;
            int px = x.asInt();
            int py = y.asInt();
            key(g, c, px + s + gap, py, s, s, "W", c.options.keyUp.isDown());
            key(g, c, px, py + s + gap, s, s, "A", c.options.keyLeft.isDown());
            key(g, c, px + s + gap, py + s + gap, s, s, "S", c.options.keyDown.isDown());
            key(g, c, px + 2 * (s + gap), py + s + gap, s, s, "D", c.options.keyRight.isDown());
            int row = py + 2 * (s + gap);
            key(g, c, px, row, s * 3 + gap * 2, s / 2 + 2, "SPACE", c.options.keyJump.isDown());
            row += s / 2 + 2 + gap;
            int bw = (s * 3 + gap * 2 - gap) / 2;
            key(g, c, px, row, bw, s, "LMB", c.options.keyAttack.isDown());
            key(g, c, px + bw + gap, row, bw, s, "RMB", c.options.keyUse.isDown());
        }
    }

    public static class Radar extends Feature {
        private final Setting x = num("X", 60, 0, 1200, 2);
        private final Setting y = num("Y", 120, 0, 700, 2);
        private final Setting radius = num("Size", 40, 24, 80, 2);
        private final Setting range = num("Range", 48, 16, 128, 8);
        private final Setting players = bool("Players", true);
        private final Setting mobs = bool("Mobs", true);

        public Radar() {
            super("Radar", Category.HUD, "A small mini-map showing nearby players and mobs.");
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public int[] hudBox() {
            return new int[]{radius.asInt() * 2, radius.asInt() * 2};
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            int cx = x.asInt() + radius.asInt();
            int cy = y.asInt() + radius.asInt();
            int r = radius.asInt();
            Gfx.circle(g, cx, cy, r, 0x90060818);
            Gfx.circle(g, cx, cy, 2, 0xFFFFFFFF);
            double yaw = Math.toRadians(c.player.getYRot());
            double cos = Math.cos(yaw);
            double sin = Math.sin(yaw);
            for (Entity e : c.level.entitiesForRendering()) {
                if (e == c.player || !(e instanceof LivingEntity)) continue;
                boolean pl = e instanceof Player;
                if (pl ? !players.on() : !(mobs.on() && e instanceof Enemy)) continue;
                double dx = e.getX() - c.player.getX();
                double dz = e.getZ() - c.player.getZ();
                if (Math.hypot(dx, dz) > range.value) continue;
                // rotate so that "up" on the radar is the way you are facing
                double rx = dx * cos + dz * sin;
                double rz = -dx * sin + dz * cos;
                int px = cx + (int) (rx / range.value * (r - 3));
                int pz = cy + (int) (rz / range.value * (r - 3));
                int col = pl ? (Targets.isFriend(e) ? 0xFF3DDC97 : 0xFFFF4D6D) : 0xFFFFC857;
                g.fill(px - 1, pz - 1, px + 2, pz + 2, col);
            }
        }
    }
}
