package io.github.onetwothreefourfivesixe.bowtelemetry;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.event.entity.player.ArrowNockEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Collects client-side player, entity and bow telemetry.
 * <p>
 * Everything here runs on the client thread: the tick handler, the bow event handlers (which
 * filter down to the local player) and the read of {@link #latest()} by the HUD. The only work
 * that leaves the thread is the finished JSON string handed to {@link TelemetryWriter}.
 */
public final class TelemetryRecorder {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DIRECTORY = "bowtelemetry";

    private static boolean capturing;
    private static boolean hudRequested = true;
    private static TelemetryWriter writer;
    private static long tick;

    private static TelemetrySample latest;
    private static int lastShotCharge = -1;
    private static float lastShotPower;

    private TelemetryRecorder() {}

    public static boolean capturing() {
        return capturing;
    }

    public static boolean hudVisible() {
        return hudRequested && TelemetryConfig.hudEnabled;
    }

    /** The most recent sample, or {@code null} before the first one is taken. */
    static TelemetrySample latest() {
        return latest;
    }

    static int lastShotCharge() {
        return lastShotCharge;
    }

    static float lastShotPower() {
        return lastShotPower;
    }

    static long writtenCount() {
        return writer == null ? 0L : writer.written();
    }

    static long droppedCount() {
        return writer == null ? 0L : writer.dropped();
    }

    public static void toggleHud() {
        hudRequested = !hudRequested;
        if (!TelemetryConfig.hudEnabled)
            message("Telemetry HUD is disabled in the mod config");
        else
            message("Telemetry HUD " + (hudRequested ? "shown" : "hidden"));
    }

    public static void toggleCapture() {
        if (capturing)
            stopCapture();
        else
            startCapture();
    }

    private static void startCapture() {
        capturing = true;
        lastShotCharge = -1;

        if (!TelemetryConfig.writeToFile) {
            message("Telemetry recording (HUD only; file output is off in the config)");
            return;
        }

        var directory = Minecraft.getInstance().gameDirectory.toPath().resolve(DIRECTORY);
        try {
            writer = TelemetryWriter.start(directory);
            LOGGER.info("Telemetry recording to {}", writer.file());
            message("Telemetry recording to " + writer.file().getFileName());
        } catch (IOException e) {
            LOGGER.error("Could not open a telemetry session in {}", directory, e);
            message("Telemetry could not open its output file; see the log");
            capturing = false;
        }
    }

    private static void stopCapture() {
        capturing = false;
        if (writer == null) {
            message("Telemetry stopped");
            return;
        }

        var file = writer.file();
        long dropped = writer.dropped();
        writer.stop();
        writer = null;

        message("Telemetry stopped: " + file.getFileName()
                + (dropped > 0 ? " (" + dropped + " samples dropped)" : ""));
    }

    /** Called from {@link TickEvent.ClientTickEvent.Post}. */
    public static void onClientTick(TickEvent.ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        TelemetryKeys.poll();

        var player = minecraft.player;
        if (player == null || minecraft.level == null) {
            // Left the world, so close the session and leave a complete file behind.
            if (capturing)
                stopCapture();
            latest = null;
            return;
        }

        tick++;
        BowBridge.afterTick(minecraft, player, tick);

        boolean due = capturing && tick % TelemetryConfig.sampleIntervalTicks == 0;
        if (!due && !hudVisible())
            return;

        var sample = collect(minecraft, player);
        latest = sample;

        if (due && writer != null)
            writer.submit(sample.toJson("sample", -1));
    }

    /** Fired when the player starts drawing a bow. */
    public static void onArrowNock(ArrowNockEvent event) {
        if (!isLocalPlayer(event.getEntity()))
            return;
        emit("nock", -1);
    }

    /**
     * Fired when the player releases a bow. {@link ArrowLooseEvent#getCharge()} is how many
     * ticks the bow was held, which is the authoritative draw value for the shot.
     */
    public static void onArrowLoose(ArrowLooseEvent event) {
        if (!isLocalPlayer(event.getEntity()))
            return;
        lastShotCharge = event.getCharge();
        lastShotPower = TelemetryMath.powerForDrawTicks(lastShotCharge);
        emit("loose", lastShotCharge);
    }

    /**
     * Fired when an item stops being used. A fired bow also reaches here, but this
     * additionally catches draws that were abandoned without shooting.
     */
    public static void onUseItemStop(LivingEntityUseItemEvent.Stop event) {
        if (!(event.getEntity() instanceof Player player) || !isLocalPlayer(player))
            return;
        if (!(event.getItem().getItem() instanceof BowItem))
            return;
        emit("draw_stop", -1);
    }

    private static void emit(String kind, int charge) {
        if (!capturing || writer == null)
            return;

        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player == null || minecraft.level == null)
            return;

        var sample = collect(minecraft, player);
        latest = sample;
        writer.submit(sample.toJson(kind, charge));
    }

    /**
     * True only for the client-side copy of the player at the keyboard. Bow events also fire
     * on the integrated server thread, and those must not touch this state.
     */
    private static boolean isLocalPlayer(Player player) {
        return player.level().isClientSide() && player == Minecraft.getInstance().player;
    }

    private static TelemetrySample collect(Minecraft minecraft, LocalPlayer player) {
        return collect(minecraft, player, TelemetryConfig.livingEntitiesOnly);
    }

    static TelemetrySample collect(Minecraft minecraft, LocalPlayer player, boolean livingOnly) {
        var pos = player.position();
        var eye = player.getEyePosition();
        var look = player.getLookAngle();
        var velocity = player.getDeltaMovement();

        float yaw = Mth.wrapDegrees(player.getYRot());
        float pitch = player.getXRot();

        var used = player.getUseItem();
        boolean drawingBow = player.isUsingItem() && used.getItem() instanceof BowItem;
        int drawTicks = drawingBow ? player.getTicksUsingItem() : 0;

        var held = player.getMainHandItem();
        boolean hasAmmo = held.getItem() instanceof BowItem && !player.getProjectile(held).isEmpty();

        int crosshairEntityId = minecraft.hitResult != null
                && minecraft.hitResult.getType() == HitResult.Type.ENTITY
                && minecraft.hitResult instanceof EntityHitResult hit
                ? hit.getEntity().getId()
                : -1;

        return new TelemetrySample(
                tick,
                System.currentTimeMillis(),
                pos.x, pos.y, pos.z,
                eye.x, eye.y, eye.z,
                yaw, pitch,
                look.x, look.y, look.z,
                velocity.x, velocity.y, velocity.z,
                velocity.length(),
                player.onGround(),
                player.isSprinting(),
                itemId(held),
                drawingBow,
                drawTicks,
                TelemetryMath.pull(drawTicks),
                TelemetryMath.powerForDrawTicks(drawTicks),
                TelemetryMath.stage(drawTicks),
                hasAmmo,
                crosshairEntityId,
                scanEntities(minecraft, player, eye, yaw, pitch, livingOnly)
        );
    }

    private static List<TelemetrySample.EntityRow> scanEntities(
            Minecraft minecraft, LocalPlayer player, Vec3 eye, float yaw, float pitch, boolean livingOnly) {

        double radius = TelemetryConfig.scanRadius;

        // getEntities takes a box, whose corners reach well past the radius; the exact
        // distance check below trims the result back to a true sphere.
        var box = player.getBoundingBox().inflate(radius);
        var found = minecraft.level.getEntities(player, box,
                entity -> EntitySelector.NO_SPECTATORS.test(entity)
                        && (!livingOnly || entity instanceof LivingEntity));

        var rows = new ArrayList<TelemetrySample.EntityRow>(found.size());
        for (Entity entity : found) {
            var target = entity.getBoundingBox().getCenter();
            double dx = target.x - eye.x;
            double dy = target.y - eye.y;
            double dz = target.z - eye.z;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (distance > radius)
                continue;

            double horizontal = Math.sqrt(dx * dx + dz * dz);
            float yawTo = TelemetryMath.yawTowards(eye.x, eye.z, target.x, target.z);
            float pitchTo = TelemetryMath.pitchTowards(dy, horizontal);

            var velocity = entity.getDeltaMovement();
            boolean living = entity instanceof LivingEntity;

            rows.add(new TelemetrySample.EntityRow(
                    entity.getId(),
                    EntityType.getKey(entity.getType()).toString(),
                    entity.getName().getString(),
                    living,
                    entity.getX(), entity.getY(), entity.getZ(),
                    velocity.x, velocity.y, velocity.z,
                    target.x, target.y, target.z,
                    distance,
                    Mth.wrapDegrees(yawTo), pitchTo,
                    Mth.wrapDegrees(yawTo - yaw), pitchTo - pitch,
                    living ? ((LivingEntity) entity).getHealth() : 0.0F,
                    living ? ((LivingEntity) entity).getMaxHealth() : 0.0F
            ));
        }

        rows.sort(Comparator.comparingDouble(TelemetrySample.EntityRow::distance));
        int cap = TelemetryConfig.maxEntities;
        return rows.size() > cap ? List.copyOf(rows.subList(0, cap)) : List.copyOf(rows);
    }

    private static String itemId(ItemStack stack) {
        if (stack.isEmpty())
            return "minecraft:air";
        var key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return key == null ? "unknown" : key.toString();
    }

    private static void message(String text) {
        var gui = Minecraft.getInstance().gui;
        if (gui != null)
            gui.hud.setOverlayMessage(Component.literal(text), false);
    }
}
