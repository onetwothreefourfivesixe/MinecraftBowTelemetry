package io.github.onetwothreefourfivesixe.bowtelemetry;

import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.event.entity.player.ArrowNockEvent;

/**
 * Wires the telemetry listeners onto their event buses.
 * <p>
 * Listeners are added explicitly rather than through {@code @EventBusSubscriber} so that each
 * one is checked against its bus at compile time. Call {@link #init()} from the mod
 * constructor, on the physical client only: every class touched here is client-side.
 */
public final class TelemetryClient {
    private TelemetryClient() {}

    public static void init() {
        // Sampling and key handling, once per client tick.
        TickEvent.ClientTickEvent.Post.BUS.addListener(TelemetryRecorder::onClientTick);

        // Applies the control program's reply before the game handles key presses.
        TickEvent.ClientTickEvent.Pre.BUS.addListener(BowBridge::onClientTickPre);

        // The /bowtarget command, which runs in this game only.
        RegisterClientCommandsEvent.BUS.addListener(BowTargets::register);
        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(BowTargets::onLoggingOut);

        // Discrete bow moments, which carry detail a 20 Hz sample can miss.
        ArrowNockEvent.BUS.addListener(TelemetryRecorder::onArrowNock);
        ArrowLooseEvent.BUS.addListener(TelemetryRecorder::onArrowLoose);
        LivingEntityUseItemEvent.Stop.BUS.addListener(TelemetryRecorder::onUseItemStop);

        // Registration events; both fire early, hence hooking them in the constructor.
        RegisterKeyMappingsEvent.BUS.addListener(TelemetryKeys::register);
        AddGuiOverlayLayersEvent.BUS.addListener(TelemetryHud::addLayer);
    }
}
