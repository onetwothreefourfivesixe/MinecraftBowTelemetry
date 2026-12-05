package com.example.examplemod.telemetry;

import com.example.examplemod.ExampleMod;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;

/**
 * Client-side settings for the telemetry recorder.
 * <p>
 * Registered as a {@link ModConfig.Type#CLIENT} spec, so these values only ever load on a
 * physical client and never take part in server sync.
 */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TelemetryConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    private static final ForgeConfigSpec.DoubleValue SCAN_RADIUS = BUILDER
            .comment("Radius in blocks around the player that entities are recorded within.")
            .defineInRange("scanRadius", 50.0D, 1.0D, 256.0D);

    private static final ForgeConfigSpec.IntValue MAX_ENTITIES = BUILDER
            .comment("Cap on how many entities a single sample records. The nearest ones are kept.")
            .defineInRange("maxEntities", 64, 1, 1024);

    private static final ForgeConfigSpec.IntValue SAMPLE_INTERVAL_TICKS = BUILDER
            .comment("Record one sample every N client ticks. 1 means every tick, i.e. 20 samples per second.")
            .defineInRange("sampleIntervalTicks", 1, 1, 200);

    private static final ForgeConfigSpec.BooleanValue LIVING_ONLY = BUILDER
            .comment("Record only living entities. Set to false to also record arrows, dropped items and the like.")
            .define("livingEntitiesOnly", true);

    private static final ForgeConfigSpec.BooleanValue WRITE_TO_FILE = BUILDER
            .comment("Write samples to a .jsonl file under <game dir>/examplemod-telemetry.")
            .define("writeToFile", true);

    private static final ForgeConfigSpec.BooleanValue HUD_ENABLED = BUILDER
            .comment("Master switch for the debug HUD. It can also be toggled in game.")
            .define("hudEnabled", true);

    private static final ForgeConfigSpec.IntValue BRIDGE_PORT = BUILDER
            .comment("Port on this computer (127.0.0.1) where the bow control program is listening.")
            .defineInRange("bridgePort", 25599, 1024, 65535);

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    public static double scanRadius = 50.0D;
    public static int maxEntities = 64;
    public static int sampleIntervalTicks = 1;
    public static boolean livingEntitiesOnly = true;
    public static boolean writeToFile = true;
    public static boolean hudEnabled = true;
    public static int bridgePort = 25599;

    private TelemetryConfig() {}

    @SubscribeEvent
    static void onLoad(final ModConfigEvent event) {
        // Every spec this mod registers fires this event, so only read our own values.
        if (event.getConfig().getType() != ModConfig.Type.CLIENT)
            return;

        scanRadius = SCAN_RADIUS.get();
        maxEntities = MAX_ENTITIES.get();
        sampleIntervalTicks = SAMPLE_INTERVAL_TICKS.get();
        livingEntitiesOnly = LIVING_ONLY.get();
        writeToFile = WRITE_TO_FILE.get();
        hudEnabled = HUD_ENABLED.get();
        bridgePort = BRIDGE_PORT.get();
    }
}
