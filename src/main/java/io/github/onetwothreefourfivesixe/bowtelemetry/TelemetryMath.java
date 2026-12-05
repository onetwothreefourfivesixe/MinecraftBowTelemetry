package io.github.onetwothreefourfivesixe.bowtelemetry;

import net.minecraft.world.item.BowItem;

/**
 * Bow draw maths, kept in one place so the HUD, the per-tick sampler and the bow event
 * handlers all report the same numbers.
 */
final class TelemetryMath {
    /**
     * Visual draw stage thresholds, as fractions of a full draw.
     * <p>
     * These mirror {@code assets/minecraft/items/bow.json}, which dispatches on
     * {@code minecraft:use_duration} scaled by 0.05 (that is, draw ticks / 20) and swaps to
     * {@code bow_pulling_1} at 0.65 and {@code bow_pulling_2} at 0.9.
     */
    private static final float STAGE_1_THRESHOLD = 0.65F;
    private static final float STAGE_2_THRESHOLD = 0.9F;

    private TelemetryMath() {}

    /** Fraction of a full draw, clamped to [0, 1]. A full draw is 20 ticks. */
    static float pull(int drawTicks) {
        float raw = drawTicks / (float) BowItem.MAX_DRAW_DURATION;
        return raw < 0.0F ? 0.0F : Math.min(raw, 1.0F);
    }

    /**
     * Launch power in [0, 1] for a given draw, using vanilla's own curve
     * ({@link BowItem#getPowerForTime}). This is not linear in {@code drawTicks}.
     */
    static float powerForDrawTicks(int drawTicks) {
        return BowItem.getPowerForTime(drawTicks);
    }

    /** The bow texture stage the player currently sees: 0, 1 or 2. */
    static int stage(int drawTicks) {
        float pull = pull(drawTicks);
        if (pull >= STAGE_2_THRESHOLD) return 2;
        if (pull >= STAGE_1_THRESHOLD) return 1;
        return 0;
    }

    /** Yaw, in Minecraft degrees, that points from {@code from} towards {@code to}. */
    static float yawTowards(double fromX, double fromZ, double toX, double toZ) {
        return (float) (Math.toDegrees(Math.atan2(toZ - fromZ, toX - fromX)) - 90.0D);
    }

    /** Pitch, in Minecraft degrees (negative is up), that points from {@code from} towards {@code to}. */
    static float pitchTowards(double dy, double horizontalDistance) {
        return (float) -Math.toDegrees(Math.atan2(dy, horizontalDistance));
    }
}
