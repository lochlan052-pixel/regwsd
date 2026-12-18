package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public final class PlayerExtras {
    private PlayerExtras() {
    }

    public static class AutoTool extends Feature {
        private final Setting switchBack = bool("Switch Back", true);
        private int prev = -1;

        public AutoTool() {
            super("AutoTool", Category.PLAYER, "Picks the fastest tool in your hotbar for the block you mine.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            Inventory inv = p.getInventory();
            boolean mining = c.screen == null && c.options.keyAttack.isDown()
                    && c.hitResult instanceof BlockHitResult bh && bh.getType() == HitResult.Type.BLOCK;
            if (!mining) {
                if (prev >= 0 && switchBack.on()) inv.setSelectedSlot(prev);
                prev = -1;
                return;
            }
            BlockHitResult bh = (BlockHitResult) c.hitResult;
            BlockState st = c.level.getBlockState(bh.getBlockPos());
            int best = inv.getSelectedSlot();
            float bestSpeed = inv.getItem(best).getDestroySpeed(st);
            for (int i = 0; i < 9; i++) {
                float sp = inv.getItem(i).getDestroySpeed(st);
                if (sp > bestSpeed + 0.01f) {
                    bestSpeed = sp;
                    best = i;
                }
            }
            if (best != inv.getSelectedSlot()) {
                if (prev < 0) prev = inv.getSelectedSlot();
                inv.setSelectedSlot(best);
            }
        }

        @Override
        public void onDisable() {
            prev = -1;
        }
    }

    public static class AutoArmor extends Feature {
        private final Setting delay = num("Delay (ticks)", 5, 1, 20, 1);

        public AutoArmor() {
            super("AutoArmor", Category.PLAYER, "Equips the best armor from your inventory.");
        }

        private static int tier(ItemStack st) {
            String n = BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
            if (n.startsWith("netherite")) return 6;
            if (n.startsWith("diamond")) return 5;
            if (n.startsWith("iron")) return 4;
            if (n.startsWith("chainmail")) return 3;
            if (n.startsWith("golden")) return 2;
            return 1;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null || p.tickCount % delay.asInt() != 0) return;
            Inventory inv = p.getInventory();
            for (int i = 0; i < 36; i++) {
                ItemStack st = inv.getItem(i);
                if (st.isEmpty()) continue;
                var eq = st.get(DataComponents.EQUIPPABLE);
                if (eq == null) continue;
                EquipmentSlot es = eq.slot();
                if (es.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) continue;
                if (BuiltInRegistries.ITEM.getKey(st.getItem()).getPath().contains("elytra")) continue;
                int menuIdx = switch (es) {
                    case HEAD -> 5;
                    case CHEST -> 6;
                    case LEGS -> 7;
                    case FEET -> 8;
                    default -> -1;
                };
                if (menuIdx < 0) continue;
                ItemStack cur = p.inventoryMenu.getSlot(menuIdx).getItem();
                int fromSlot = i < 9 ? i + 36 : i;
                if (cur.isEmpty()) {
                    c.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, fromSlot, 0, ClickType.QUICK_MOVE, p);
                    return;
                }
                if (tier(st) > tier(cur)) {
                    // take the worse piece off first; the better one goes on next pass
                    c.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, menuIdx, 0, ClickType.QUICK_MOVE, p);
                    return;
                }
            }
        }
    }

    public static class InventoryManager extends Feature {
        private final Setting delay = num("Delay (ticks)", 10, 2, 40, 1);
        private final Setting flesh = bool("Rotten Flesh", true);
        private final Setting eye = bool("Spider Eye", true);
        private final Setting potato = bool("Poisonous Potato", true);
        private final Setting puffer = bool("Pufferfish", false);

        public InventoryManager() {
            super("InventoryManager", Category.PLAYER, "Drops junk items from your inventory automatically.");
        }

        private boolean junk(ItemStack st) {
            return (flesh.on() && st.is(Items.ROTTEN_FLESH))
                    || (eye.on() && st.is(Items.SPIDER_EYE))
                    || (potato.on() && st.is(Items.POISONOUS_POTATO))
                    || (puffer.on() && st.is(Items.PUFFERFISH));
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null || p.tickCount % delay.asInt() != 0) return;
            Inventory inv = p.getInventory();
            for (int i = 0; i < 36; i++) {
                if (junk(inv.getItem(i))) {
                    int menuSlot = i < 9 ? i + 36 : i;
                    c.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, menuSlot, 1, ClickType.THROW, p);
                    return;
                }
            }
        }
    }

    public static class FastPlace extends Feature {
        private final Setting delay = num("Delay (ticks)", 1, 0, 4, 1);
        private int timer;

        public FastPlace() {
            super("FastPlace", Category.PLAYER, "Places blocks faster while you hold the use button.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null || !c.options.keyUse.isDown()) return;
            if (timer-- > 0) return;
            timer = delay.asInt() + 1;
            if (!(p.getMainHandItem().getItem() instanceof BlockItem)) return;
            if (c.hitResult instanceof BlockHitResult bh && bh.getType() == HitResult.Type.BLOCK) {
                if (c.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, bh).consumesAction()) {
                    p.swing(InteractionHand.MAIN_HAND);
                }
            }
        }
    }

    public static class FastUse extends Feature {
        private final Setting delay = num("Delay (ticks)", 2, 0, 10, 1);
        private final Setting pearls = bool("Pearls", true);
        private final Setting xp = bool("XP Bottles", true);
        private final Setting snow = bool("Snowballs / Eggs", true);
        private int timer;

        public FastUse() {
            super("FastUse", Category.PLAYER, "Throws pearls, XP bottles, snowballs and eggs faster while holding use.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null || !c.options.keyUse.isDown()) return;
            if (timer-- > 0) return;
            timer = delay.asInt() + 1;
            ItemStack st = p.getMainHandItem();
            boolean ok = (pearls.on() && st.is(Items.ENDER_PEARL))
                    || (xp.on() && st.is(Items.EXPERIENCE_BOTTLE))
                    || (snow.on() && (st.is(Items.SNOWBALL) || st.is(Items.EGG)));
            if (!ok) return;
            if (c.gameMode.useItem(p, InteractionHand.MAIN_HAND).consumesAction()) {
                p.swing(InteractionHand.MAIN_HAND);
            }
        }
    }

    public static class AntiAFK extends Feature {
        private final Setting interval = num("Interval (sec)", 15, 3, 120, 1);
        private final Setting look = bool("Look Around", true);

        public AntiAFK() {
            super("AntiAFK", Category.PLAYER, "Jumps and looks around now and then so you are not kicked for idling.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            int period = interval.asInt() * 20;
            int phase = p.tickCount % period;
            if (phase == 0) {
                c.options.keyJump.setDown(true);
                if (look.on()) p.setYRot(p.getYRot() + (float) ((Math.random() - 0.5) * 40.0));
            } else if (phase == 2) {
                c.options.keyJump.setDown(false);
            }
        }

        @Override
        public void onDisable() {
            Minecraft.getInstance().options.keyJump.setDown(false);
        }
    }

    public static class AutoEat extends Feature {
        private final Setting hunger = num("Eat Below Food", 14, 1, 19, 1);
        private final Setting avoidBad = bool("Avoid Bad Food", true);
        private int prev = -1;
        private boolean pressing;

        public AutoEat() {
            super("AutoEat", Category.PLAYER, "Eats food from your hotbar when you get hungry.");
        }

        private boolean bad(ItemStack st) {
            return avoidBad.on() && (st.is(Items.ROTTEN_FLESH) || st.is(Items.SPIDER_EYE) || st.is(Items.POISONOUS_POTATO)
                    || st.is(Items.PUFFERFISH) || st.is(Items.CHORUS_FRUIT) || st.is(Items.ENCHANTED_GOLDEN_APPLE));
        }

        private void stop(Minecraft c) {
            if (pressing) {
                c.options.keyUse.setDown(false);
                pressing = false;
            }
            if (prev >= 0 && c.player != null) c.player.getInventory().setSelectedSlot(prev);
            prev = -1;
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null) return;
            boolean hungry = p.getFoodData().getFoodLevel() <= hunger.asInt();
            if (!hungry) {
                stop(c);
                return;
            }
            if (p.isUsingItem()) return;
            Inventory inv = p.getInventory();
            int slot = -1;
            for (int i = 0; i < 9; i++) {
                ItemStack st = inv.getItem(i);
                if (!st.isEmpty() && st.has(DataComponents.FOOD) && !bad(st)) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0) {
                stop(c);
                return;
            }
            if (prev < 0) prev = inv.getSelectedSlot();
            inv.setSelectedSlot(slot);
            c.options.keyUse.setDown(true);
            pressing = true;
        }

        @Override
        public void onDisable() {
            stop(Minecraft.getInstance());
        }
    }
}
