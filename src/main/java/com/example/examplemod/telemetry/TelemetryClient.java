package com.example.examplemod.telemetry;

import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.event.entity.player.ArrowNockEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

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

        // The /bowtarget command, on the single-player world's own server.
        RegisterCommandsEvent.BUS.addListener(BowTargets::register);
        ServerStoppedEvent.BUS.addListener(BowTargets::onServerStopped);

        // Discrete bow moments, which carry detail a 20 Hz sample can miss.
        ArrowNockEvent.BUS.addListener(TelemetryRecorder::onArrowNock);
        ArrowLooseEvent.BUS.addListener(TelemetryRecorder::onArrowLoose);
        LivingEntityUseItemEvent.Stop.BUS.addListener(TelemetryRecorder::onUseItemStop);

        // Registration events; both fire early, hence hooking them in the constructor.
        RegisterKeyMappingsEvent.BUS.addListener(TelemetryKeys::register);
        AddGuiOverlayLayersEvent.BUS.addListener(TelemetryHud::addLayer);
    }
}
