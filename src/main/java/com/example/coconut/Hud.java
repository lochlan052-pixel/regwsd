package com.example.coconut;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.Identifier;

/** Lets modules draw on the screen (watermark, keystrokes, radar). */
final class Hud {
    private Hud() {
    }

    static void init() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("coconut", "hud"),
                (g, deltaTracker) -> render(g));
    }

    private static void render(GuiGraphics g) {
        Minecraft c = Minecraft.getInstance();
        if (c.player == null || c.level == null || c.options.hideGui) return;
        Notifications.render(g, c);
        for (Feature f : Features.ALL) {
            if (!f.isEnabled()) continue;
            try {
                f.onHud(g, c);
            } catch (Exception e) {
                System.err.println("[coconut] " + f.name + " hud crashed and was disabled: " + e);
                f.setEnabled(false);
            }
        }
    }
}
