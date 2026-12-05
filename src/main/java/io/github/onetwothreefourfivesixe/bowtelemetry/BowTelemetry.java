package io.github.onetwothreefourfivesixe.bowtelemetry;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Entry point for Bow Telemetry, which records bow-shooting data for training a model and
 * lets a local program control the bow.
 * <p>
 * Everything the mod does runs on the client, so on a dedicated server it loads and does
 * nothing.
 */
@Mod(BowTelemetry.MODID)
public final class BowTelemetry {
    /** Must match {@code modId} in {@code META-INF/mods.toml}. */
    public static final String MODID = "bowtelemetry";

    public BowTelemetry(FMLJavaModLoadingContext context) {
        // The settings and the listeners both touch classes that do not exist on a
        // dedicated server, so guard them on the dist.
        if (FMLEnvironment.dist == Dist.CLIENT) {
            context.registerConfig(ModConfig.Type.CLIENT, TelemetryConfig.SPEC);
            TelemetryClient.init();
        }
    }
}
