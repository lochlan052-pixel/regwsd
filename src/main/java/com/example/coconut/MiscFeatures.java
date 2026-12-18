package com.example.coconut;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public final class MiscFeatures {
    private MiscFeatures() {
    }

    public static class AutoRespawn extends Feature {
        public AutoRespawn() {
            super("AutoRespawn", Category.PLAYER, "Respawns instantly when you die.");
        }

        @Override
        public void onTick(Minecraft c) {
            if (c.screen instanceof DeathScreen) {
                c.player.respawn();
            }
        }
    }

    public static class EntityRadar extends Feature {
        private final Setting range = num("Range", 128, 32, 512, 32);

        public EntityRadar() {
            super("EntityRadar", Category.UTILITY, "Shows the nearest player and their distance above your hotbar.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer me = c.player;
            if (me.tickCount % 10 != 0) return;
            AbstractClientPlayer nearest = null;
            double best = Double.MAX_VALUE;
            for (AbstractClientPlayer p : c.level.players()) {
                if (p == me) continue;
                double d = me.distanceTo(p);
                if (d <= range.value && d < best) {
                    best = d;
                    nearest = p;
                }
            }
            if (nearest != null) {
                me.displayClientMessage(Component.literal(
                        "Nearest: " + nearest.getName().getString() + " (" + Math.round(best) + "m)"), true);
            }
        }
    }

    public static class CoordLogger extends Feature {
        private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("coconut-coords.txt");
        private final Setting seconds = num("Every (sec)", 30, 5, 300, 5);

        public CoordLogger() {
            super("CoordLogger", Category.UTILITY, "Writes your position to config/coconut-coords.txt.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p.tickCount % (seconds.asInt() * 20) != 0) return;
            String line = String.format("%s  %s  X=%d Y=%d Z=%d%n",
                    LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                    c.level.dimension(),
                    (int) Math.floor(p.getX()), (int) Math.floor(p.getY()), (int) Math.floor(p.getZ()));
            try {
                Files.writeString(FILE, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ignored) {
            }
        }
    }
}
