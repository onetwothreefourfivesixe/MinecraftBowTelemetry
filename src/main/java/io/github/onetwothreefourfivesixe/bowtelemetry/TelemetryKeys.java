package com.example.examplemod.telemetry;

import com.example.examplemod.ExampleMod;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;

/**
 * Key bindings for the telemetry recorder and bow control. All default to keys vanilla leaves free, and
 * each can be rebound through Options -> Controls.
 */
public final class TelemetryKeys {
    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ExampleMod.MODID, "telemetry"));

    /** Starts or stops a recording session. */
    public static final KeyMapping TOGGLE_CAPTURE =
            new KeyMapping("key.examplemod.toggle_capture", InputConstants.KEY_O, CATEGORY);

    /** Shows or hides the on-screen readout. */
    public static final KeyMapping TOGGLE_HUD =
            new KeyMapping("key.examplemod.toggle_hud", InputConstants.KEY_K, CATEGORY);

    private TelemetryKeys() {}

    /** Starts or stops letting a local program control the bow. */
    public static final KeyMapping TOGGLE_BRIDGE =
            new KeyMapping("key.examplemod.toggle_bridge", InputConstants.KEY_J, CATEGORY);

    public static void register(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_CAPTURE);
        event.register(TOGGLE_HUD);
        event.register(TOGGLE_BRIDGE);
    }

    /**
     * Drains any presses queued since the last client tick.
     * <p>
     * {@link KeyMapping#consumeClick()} pops one press per call, so this loops to stay
     * correct if the game stutters and several presses land in one tick.
     */
    static void poll() {
        while (TOGGLE_CAPTURE.consumeClick())
            TelemetryRecorder.toggleCapture();

        while (TOGGLE_HUD.consumeClick())
            TelemetryRecorder.toggleHud();

        while (TOGGLE_BRIDGE.consumeClick())
            BowBridge.toggle();
    }
}
