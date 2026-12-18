package com.example.coconut;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.LinkedHashMap;
import java.util.Map;

public class CoconutClient implements ClientModInitializer {
    public static ModConfig CONFIG;

    private KeyMapping guiKey;
    private KeyMapping waypointKey;
    public static final Map<Feature, KeyMapping> KEYS = new LinkedHashMap<>();
    private final KeyMapping[] macroKeys = new KeyMapping[4];

    private static KeyMapping reg(String name, int key, KeyMapping.Category cat) {
        return KeyBindingHelper.registerKeyBinding(new KeyMapping(name, InputConstants.Type.KEYSYM, key, cat));
    }

    @Override
    public void onInitializeClient() {
        CONFIG = ModConfig.load();
        Features.init(CONFIG);
        Stats.init(CONFIG);
        Draw.init();
        Hud.init();
        Commands.init();

        KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("coconut", "coconut"));
        guiKey = reg("Coconut: Open Click GUI", GLFW.GLFW_KEY_RIGHT_SHIFT, cat);
        waypointKey = reg("Coconut: Save Waypoint Here", GLFW.GLFW_KEY_B, cat);
        for (int i = 0; i < 4; i++) {
            macroKeys[i] = reg("Coconut: Macro " + (i + 1), GLFW.GLFW_KEY_UNKNOWN, cat);
        }
        // Every module gets an unbound hotkey. Set them in Options > Controls > Key Binds.
        for (Feature f : Features.ALL) {
            KEYS.put(f, reg("Coconut: Toggle " + f.name, GLFW.GLFW_KEY_UNKNOWN, cat));
        }

        Features.save();
        Notifications.ready = true;
        ClientTickEvents.START_CLIENT_TICK.register(this::onPreTick);
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
    }

    private void onPreTick(Minecraft client) {
        if (client.player == null || client.level == null) {
            return;
        }
        for (Feature f : Features.ALL) {
            if (!f.isEnabled()) continue;
            try {
                f.onPreTick(client);
            } catch (Exception e) {
                System.err.println("[coconut] " + f.name + " crashed and was disabled: " + e);
                f.setEnabled(false);
            }
        }
    }

    private void onTick(Minecraft client) {
        while (guiKey.consumeClick()) {
            if (client.player != null && client.screen == null) {
                client.setScreen(new ClickGuiScreen());
            }
        }

        while (waypointKey.consumeClick()) {
            if (client.player != null && client.level != null && client.screen == null) {
                Waypoints.addHere(client);
            }
        }

        for (Map.Entry<Feature, KeyMapping> en : KEYS.entrySet()) {
            while (en.getValue().consumeClick()) {
                Feature f = en.getKey();
                f.toggle();
                Features.save();
            }
        }

        for (int i = 0; i < 4; i++) {
            while (macroKeys[i].consumeClick()) {
                Feature m = Features.get("macros");
                if (m != null && m.isEnabled() && client.player != null && client.screen == null) {
                    MiscExtras.Macros.run(client, i);
                }
            }
        }

        if (client.player == null || client.level == null) {
            for (Feature f : Features.ALL) {
                if (f.isEnabled() && f.s("Auto Disable on Leave").on()) f.setEnabled(false);
            }
            return;
        }
        Stats.tick();
        for (Feature f : Features.ALL) {
            if (!f.isEnabled()) continue;
            try {
                f.onTick(client);
            } catch (Exception e) {
                System.err.println("[coconut] " + f.name + " crashed and was disabled: " + e);
                f.setEnabled(false);
            }
        }
    }
}
