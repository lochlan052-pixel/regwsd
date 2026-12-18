package com.example.coconut;

import net.minecraft.client.Minecraft;

public final class MiscExtras {
    private MiscExtras() {
    }

    /** Holds the look of the Click GUI. Open the GUI with Right Shift. */
    public static class ClickGui extends Feature {
        public ClickGui() {
            super("ClickGUI", Category.MISC, "Look of the menu: colours, gradients, corner radius, space effects and toast alerts.");
            mode("Theme", 0, "Cosmos", "Nebula", "Aurora", "Solar");
            mode("Colour Mode", 1, "Static", "Gradient", "Rainbow", "Pulse");
            num("Accent R", 123, 0, 255, 1);
            num("Accent G", 92, 0, 255, 1);
            num("Accent B", 255, 0, 255, 1);
            num("Accent 2 R", 255, 0, 255, 1);
            num("Accent 2 G", 111, 0, 255, 1);
            num("Accent 2 B", 181, 0, 255, 1);
            num("Corner Radius", 5, 0, 10, 1);
            mode("Start In", 0, "Windows", "Hub");
            mode("Performance Mode", 0, "Auto", "Normal", "Low");
            num("Background R", 11, 0, 255, 1);
            num("Background G", 13, 0, 255, 1);
            num("Background B", 30, 0, 255, 1);
            num("Module BG R", 18, 0, 255, 1);
            num("Module BG G", 21, 0, 255, 1);
            num("Module BG B", 48, 0, 255, 1);
            num("Text R", 255, 0, 255, 1);
            num("Text G", 255, 0, 255, 1);
            num("Text B", 255, 0, 255, 1);
            mode("Toggle Style", 0, "Pill", "Square");
            mode("Slider Style", 0, "Rounded", "Flat");
            bool("Shadows", true);
            num("Backdrop Dim", 0.25, 0.0, 0.8, 0.05);
            num("UI Scale", 1.0, 0.7, 1.5, 0.05);
            bool("Custom Font (Inter)", false);
            num("Panel Opacity", 0.82, 0.4, 1.0, 0.02);
            num("Animation Speed", 0.3, 0.1, 1.0, 0.05);
            bool("Stars", true);
            num("Star Speed", 1.0, 0.0, 4.0, 0.25);
            bool("Planets", true);
            bool("Shooting Stars", true);
            bool("Expert Mode", false);
            bool("Open Animation", true);
            bool("Click Effects", true);
            bool("UI Sounds", false);
            bool("Toggle Alerts", true);
            mode("Toast Position", 0, "Top Right", "Bottom Right", "Off");
            num("Notification Time", 3, 1, 10, 1);
        }

        @Override
        public boolean defaultEnabled() {
            return true;
        }

        @Override
        public void onTick(Minecraft c) {
        }
    }

    /** Four chat macros. Set the text with .macro <1-4> <text>; bind keys in Controls. */
    public static class Macros extends Feature {
        public Macros() {
            super("Macros", Category.UTILITY, "Enables the four macro keys (default J K L ;). Set text with .macro <1-4> <text>.");
        }

        @Override
        public boolean defaultEnabled() {
            return true;
        }

        @Override
        public void onTick(Minecraft c) {
        }

        public static void run(Minecraft c, int index) {
            Feature f = Features.get("macros");
            if (f == null || !f.isEnabled() || c.player == null || c.player.connection == null) return;
            if (index < 0 || index >= CoconutClient.CONFIG.macros.size()) return;
            String text = CoconutClient.CONFIG.macros.get(index);
            if (text == null || text.isBlank()) return;
            if (text.startsWith("/")) c.player.connection.sendCommand(text.substring(1));
            else c.player.connection.sendChat(text);
        }
    }

    public static class Performance extends Feature {
        private final Setting render = num("Render Distance", 8, 2, 32, 1);
        private final Setting entities = num("Entity Distance", 0.75, 0.5, 5.0, 0.25);
        private int prevRender = -1;
        private double prevEntity = -1;

        public Performance() {
            super("Performance", Category.UTILITY, "Lowers render and entity distance for more FPS. Restores your values when off.");
        }

        @Override
        public void onTick(Minecraft c) {
            if (prevRender < 0) {
                prevRender = c.options.renderDistance().get();
                prevEntity = c.options.entityDistanceScaling().get();
            }
            if (c.options.renderDistance().get() != render.asInt()) c.options.renderDistance().set(render.asInt());
            if (Math.abs(c.options.entityDistanceScaling().get() - entities.value) > 0.001)
                c.options.entityDistanceScaling().set(entities.value);
        }

        @Override
        public void onDisable() {
            Minecraft c = Minecraft.getInstance();
            if (prevRender > 0) {
                c.options.renderDistance().set(prevRender);
                c.options.entityDistanceScaling().set(prevEntity);
            }
            prevRender = -1;
        }
    }
}
