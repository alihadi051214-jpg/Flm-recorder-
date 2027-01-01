package dev.flm.recorder.client;

import dev.flm.recorder.client.gui.Hud;
import dev.flm.recorder.client.gui.MainScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FlmClient implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("flmrecorder");

    private static Config config;
    private static Recorder recorder;
    private static final ExportTask export = new ExportTask();
    private static final CameraReplay replay = new CameraReplay();

    public static Config config() { return config; }
    public static Recorder recorder() { return recorder; }
    public static ExportTask export() { return export; }
    public static CameraReplay replay() { return replay; }

    @Override public void onInitializeClient() {
        config = new Config(net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir());
        recorder = new Recorder(config);

        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of("flmrecorder", "keys"));
        KeyBinding record = key("record", GLFW.GLFW_KEY_F6, category);
        KeyBinding pause = key("pause", GLFW.GLFW_KEY_F7, category);
        KeyBinding menu = key("menu", GLFW.GLFW_KEY_F8, category);

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (record.wasPressed()) {
                if (recorder.state() == Recorder.State.IDLE) recorder.start();
                else recorder.stop();
            }
            while (pause.wasPressed()) recorder.togglePause();
            while (menu.wasPressed()) mc.setScreen(new MainScreen(null));
            if (mc.world == null) {
                recorder.stop();
                replay.cancel();
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            recorder.stop();
            replay.cancel();
        });

        HudElementRegistry.addLast(Identifier.of("flmrecorder", "hud"), new Hud());

        // a tappable way in for touch screens
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (screen instanceof GameMenuScreen) {
                Screens.getButtons(screen).add(ButtonWidget
                        .builder(Text.literal("FLM Recorder"), b -> mc.setScreen(new MainScreen(screen)))
                        .dimensions(4, 4, 90, 20).build());
            }
        });
    }

    private static KeyBinding key(String name, int code, KeyBinding.Category category) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding("key.flmrecorder." + name, code, category));
    }

    /** Called by the mixin after the world has been drawn. */
    public static void onWorldRendered() {
        if (recorder == null) return;
        recorder.onWorldRendered();
        replay.onWorldRendered();
    }

    public static void say(String message) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null) mc.player.sendMessage(Text.literal("[FLM] " + message), false);
    }
}
