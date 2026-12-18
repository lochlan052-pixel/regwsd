package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** More HUD widgets. All have X / Y settings and can be dragged in the HUD Editor. */
public final class HudExtras {
    private HudExtras() {
    }

    public static class TargetHud extends Feature {
        private final Setting x = num("X", 300, 0, 1200, 2);
        private final Setting y = num("Y", 200, 0, 700, 2);
        private final Setting range = num("Range", 10, 3, 30, 1);
        private final Setting smooth = bool("Smooth Health Bar", true);
        private float shown = -1;

        public TargetHud() {
            super("TargetHUD", Category.HUD, "Shows the name and health of the player or mob you are fighting.");
        }

        @Override
        public int[] hudBox() {
            return new int[]{120, 34};
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            LivingEntity t = null;
            Entity pick = c.crosshairPickEntity;
            if (pick instanceof LivingEntity le && le.isAlive()) t = le;
            if (t == null) t = Targets.nearest(c, range.value, true, true);
            if (t == null) {
                shown = -1;
                return;
            }
            float hp = Math.max(0, t.getHealth());
            float max = Math.max(1, t.getMaxHealth());
            if (shown < 0 || !smooth.on()) shown = hp;
            else shown += (hp - shown) * 0.15f;
            int px = x.asInt();
            int py = y.asInt();
            Gfx.rrect(g, px, py, px + 120, py + 34, Theme.radius(), 0xC00A0C1E);
            g.drawString(c.font, t.getName().getString(), px + 6, py + 5, 0xFFFFFFFF);
            String hs = String.format("%.1f", hp);
            g.drawString(c.font, hs, px + 114 - c.font.width(hs), py + 5, 0xFFC9CDE8);
            int bw = 108;
            Gfx.rrect(g, px + 6, py + 20, px + 6 + bw, py + 27, 3, 0x60FFFFFF);
            int fill = (int) (bw * Math.max(0, Math.min(1, shown / max)));
            Gfx.rrect(g, px + 6, py + 20, px + 6 + Math.max(fill, 2), py + 27, 3, Theme.accent());
        }
    }

    public static class ArmorStatus extends Feature {
        private final Setting x = num("X", 4, 0, 1200, 2);
        private final Setting y = num("Y", 200, 0, 700, 2);
        private final Setting bars = bool("Durability Bars", true);

        public ArmorStatus() {
            super("ArmorStatus", Category.HUD, "Shows your armor pieces and their durability.");
        }

        @Override
        public int[] hudBox() {
            return new int[]{20, 72};
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
            int py = y.asInt();
            for (EquipmentSlot es : slots) {
                ItemStack st = c.player.getItemBySlot(es);
                if (!st.isEmpty()) {
                    g.renderItem(st, x.asInt(), py);
                    if (bars.on()) g.renderItemDecorations(c.font, st, x.asInt(), py);
                }
                py += 18;
            }
        }
    }

    public static class PotionEffects extends Feature {
        private final Setting x = num("X", 4, 0, 1200, 2);
        private final Setting y = num("Y", 100, 0, 700, 2);

        public PotionEffects() {
            super("PotionEffects", Category.HUD, "Lists your active potion effects with timers.");
        }

        @Override
        public int[] hudBox() {
            return new int[]{100, 40};
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            int py = y.asInt();
            for (MobEffectInstance e : c.player.getActiveEffects()) {
                String name = e.getEffect().value().getDisplayName().getString();
                if (e.getAmplifier() > 0) name += " " + (e.getAmplifier() + 1);
                String time = e.isInfiniteDuration() ? "inf" : Stats.time(e.getDuration());
                int col = e.getDuration() < 200 && !e.isInfiniteDuration() ? 0xFFFF6B81 : 0xFFE8E8F0;
                g.drawString(c.font, name + "  " + time, x.asInt(), py, col);
                py += 11;
            }
        }
    }

    public static class SessionInfo extends Feature {
        private final Setting x = num("X", 4, 0, 1200, 2);
        private final Setting y = num("Y", 160, 0, 700, 2);

        public SessionInfo() {
            super("SessionInfo", Category.HUD, "Shows time played this session and how many modules are on.");
        }

        @Override
        public int[] hudBox() {
            return new int[]{110, 34};
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            int on = 0;
            for (Feature f : Features.ALL) if (f.isEnabled()) on++;
            Gfx.rrect(g, x.asInt(), y.asInt(), x.asInt() + 110, y.asInt() + 34, Theme.radius(), 0xA00A0C1E);
            g.drawString(c.font, "Session " + Stats.time(Stats.sessionTicks), x.asInt() + 6, y.asInt() + 5, 0xFFE8E8F0);
            g.drawString(c.font, on + " modules on", x.asInt() + 6, y.asInt() + 18, 0xFFB8BCD6);
        }
    }

    public static class PerfMonitor extends Feature {
        private final Setting x = num("X", 4, 0, 1200, 2);
        private final Setting y = num("Y", 40, 0, 700, 2);
        private final Setting graph = bool("FPS Graph", true);
        private final Setting ping = bool("Show Ping", true);
        private final int[] history = new int[60];
        private int head;

        public PerfMonitor() {
            super("PerfMonitor", Category.HUD, "FPS, ping and a small frame-rate graph.");
        }

        @Override
        public int[] hudBox() {
            return new int[]{124, graph.on() ? 52 : 28};
        }

        @Override
        public void onTick(Minecraft c) {
            history[head] = c.getFps();
            head = (head + 1) % history.length;
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            int px = x.asInt();
            int py = y.asInt();
            int[] box = hudBox();
            Gfx.rrect(g, px, py, px + box[0], py + box[1], Theme.radius(), 0xA00A0C1E);
            int fps = c.getFps();
            int col = fps >= 60 ? 0xFF3DDC97 : (fps >= 30 ? 0xFFFFC857 : 0xFFFF6B81);
            g.drawString(c.font, fps + " FPS", px + 6, py + 5, col);
            if (ping.on() && c.player != null && c.player.connection != null) {
                var info = c.player.connection.getPlayerInfo(c.player.getUUID());
                if (info != null) {
                    String s = info.getLatency() + " ms";
                    g.drawString(c.font, s, px + box[0] - 6 - c.font.width(s), py + 5, 0xFFC9CDE8);
                }
            }
            if (graph.on()) {
                int max = 60;
                for (int v : history) max = Math.max(max, v);
                for (int i = 0; i < history.length; i++) {
                    int v = history[(head + i) % history.length];
                    int bh = (int) (24.0 * v / max);
                    g.fill(px + 6 + i * 2, py + 46 - bh, px + 8 + i * 2, py + 46, Gfx.alpha(Theme.accent(i / 60f), 0xC0));
                }
            }
        }
    }

    /** Side panel: armour, held weapon and off hand durability, health, food and PvP item counts. */
    public static class CombatHud extends Feature {
        private final Setting x = num("X", 1200, 0, 1200, 2);
        private final Setting y = num("Y", 60, 0, 700, 2);
        private final Setting scale = num("Scale", 1.0, 0.6, 1.6, 0.1);
        private final Setting bg = bool("Background", true);
        private final Setting armor = bool("Armor", true);
        private final Setting weapon = bool("Held Weapon", true);
        private final Setting offhand = bool("Off Hand", true);
        private final Setting health = bool("Health", true);
        private final Setting food = bool("Hunger", true);
        private final Setting counts = bool("Item Counts", true);
        private final Setting text = mode("Durability Text", 0, "Percent", "Left / Max", "Hidden");
        private final Setting warn = num("Warn Below %", 15, 0, 50, 5);

        private static final int W = 104;

        @Override
        public boolean defaultEnabled() {
            return true;
        }

        public CombatHud() {
            super("CombatHUD", Category.HUD, "Side panel with armour, held weapon and off hand durability, health, hunger and totem / apple / crystal / pearl counts.");
            groupOf("Layout", "X", "Y", "Scale", "Background");
            groupOf("Show", "Armor", "Held Weapon", "Off Hand", "Health", "Hunger", "Item Counts");
            groupOf("Durability", "Durability Text", "Warn Below %");
        }

        private int rows() {
            int r = 0;
            if (armor.on()) r += 4;
            if (weapon.on()) r++;
            if (offhand.on()) r++;
            return r;
        }

        private int height() {
            int h = 6 + rows() * 18;
            if (health.on()) h += 12;
            if (food.on()) h += 12;
            if (counts.on()) h += 18;
            return Math.max(h, 12);
        }

        @Override
        public int[] hudBox() {
            return new int[]{(int) (W * scale.value), (int) (height() * scale.value)};
        }

        @Override
        public void onTick(Minecraft c) {
        }

        private static int durColor(float pct) {
            return Gfx.lerp(0xFFFF4D4D, 0xFF4DFF88, Math.min(1f, pct * 1.3f));
        }

        private void itemRow(GuiGraphics g, Minecraft c, ItemStack st, int px, int py) {
            if (st.isEmpty()) {
                g.drawString(c.font, "-", px + 6, py + 4, 0xFF5E6488, true);
                return;
            }
            g.renderItem(st, px, py);
            if (st.getCount() > 1) g.renderItemDecorations(c.font, st, px, py);
            if (!st.isDamageableItem()) {
                if (st.getCount() <= 1) g.drawString(c.font, st.getHoverName().getString().length() > 14 ? st.getHoverName().getString().substring(0, 14) : st.getHoverName().getString(), px + 20, py + 4, 0xFFC9CDE8, true);
                return;
            }
            int max = st.getMaxDamage();
            int left = max - st.getDamageValue();
            float pct = left / (float) max;
            int col = durColor(pct);
            boolean low = pct * 100f <= warn.value;
            if (low && (System.currentTimeMillis() / 400) % 2 == 0) col = 0xFFFF2020;
            int tx = px + 20;
            switch (text.asInt()) {
                case 0 -> g.drawString(c.font, (int) Math.round(pct * 100) + "%", tx, py, col, true);
                case 1 -> g.drawString(c.font, left + "/" + max, tx, py, col, true);
                default -> {
                }
            }
            int bw = W - 26;
            g.fill(tx, py + 11, tx + bw, py + 14, 0xFF1A1D33);
            g.fill(tx, py + 11, tx + Math.max(1, (int) (bw * pct)), py + 14, col);
        }

        private static int count(LocalPlayer p, net.minecraft.world.item.Item a, net.minecraft.world.item.Item b) {
            int n = 0;
            var inv = p.getInventory();
            for (int i = 0; i < 36; i++) {
                ItemStack st = inv.getItem(i);
                if (st.is(a) || (b != null && st.is(b))) n += st.getCount();
            }
            ItemStack off = p.getOffhandItem();
            if (off.is(a) || (b != null && off.is(b))) n += off.getCount();
            return n;
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            LocalPlayer p = c.player;
            if (p == null) return;
            float sc = (float) scale.value;
            int sw = c.getWindow().getGuiScaledWidth();
            int px = Math.min(x.asInt(), (int) (sw - W * sc - 2));
            int h = height();
            var ps = g.pose();
            ps.pushMatrix();
            ps.translate(px, y.asInt());
            ps.scale(sc, sc);
            if (bg.on()) g.fill(0, 0, W, h, 0x90080A18);
            int ry = 3;
            if (armor.on()) {
                net.minecraft.world.entity.EquipmentSlot[] slots = {net.minecraft.world.entity.EquipmentSlot.HEAD,
                        net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS,
                        net.minecraft.world.entity.EquipmentSlot.FEET};
                for (var es : slots) {
                    itemRow(g, c, p.getItemBySlot(es), 3, ry);
                    ry += 18;
                }
            }
            if (weapon.on()) {
                itemRow(g, c, p.getMainHandItem(), 3, ry);
                ry += 18;
            }
            if (offhand.on()) {
                itemRow(g, c, p.getOffhandItem(), 3, ry);
                ry += 18;
            }
            if (health.on()) {
                float hp = p.getHealth();
                float max = Math.max(1f, p.getMaxHealth());
                float ab = p.getAbsorptionAmount();
                g.fill(3, ry + 1, W - 3, ry + 9, 0xFF1A1D33);
                g.fill(3, ry + 1, 3 + Math.max(1, (int) ((W - 6) * Math.min(1f, hp / max))), ry + 9, hp / max < 0.3f ? 0xFFFF3B3B : 0xFFE5484D);
                if (ab > 0) g.fill(3, ry + 1, 3 + Math.min(W - 6, (int) ((W - 6) * ab / max)), ry + 3, 0xFFFFD84D);
                String t = String.format("%.1f", hp / 2f) + (ab > 0 ? " +" + String.format("%.1f", ab / 2f) : "");
                g.drawString(c.font, t, 6, ry + 1, 0xFFFFFFFF, true);
                ry += 12;
            }
            if (food.on()) {
                int f = p.getFoodData().getFoodLevel();
                g.fill(3, ry + 1, W - 3, ry + 9, 0xFF1A1D33);
                g.fill(3, ry + 1, 3 + Math.max(1, (int) ((W - 6) * f / 20f)), ry + 9, 0xFFD9822B);
                g.drawString(c.font, String.valueOf(f), 6, ry + 1, 0xFFFFFFFF, true);
                ry += 12;
            }
            if (counts.on()) {
                ItemStack[] icons = {new ItemStack(net.minecraft.world.item.Items.TOTEM_OF_UNDYING), new ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE),
                        new ItemStack(net.minecraft.world.item.Items.END_CRYSTAL), new ItemStack(net.minecraft.world.item.Items.ENDER_PEARL)};
                int[] n = {count(p, net.minecraft.world.item.Items.TOTEM_OF_UNDYING, null),
                        count(p, net.minecraft.world.item.Items.GOLDEN_APPLE, net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE),
                        count(p, net.minecraft.world.item.Items.END_CRYSTAL, null), count(p, net.minecraft.world.item.Items.ENDER_PEARL, null)};
                for (int i = 0; i < 4; i++) {
                    int cx = 2 + i * 25;
                    g.renderItem(icons[i], cx, ry);
                    g.drawString(c.font, String.valueOf(n[i]), cx + 10, ry + 9, n[i] == 0 ? 0xFF8A8FAD : 0xFFFFFFFF, true);
                }
            }
            ps.popMatrix();
        }
    }
}
