package io.github.onetwothreefourfivesixe.bowtelemetry;

import java.util.List;

/**
 * One immutable snapshot of the local player, their bow, and the entities around them.
 * <p>
 * Built on the client thread and then serialised to a single JSON line, which is the only
 * thing handed to the writer thread.
 */
record TelemetrySample(
        long tick,
        long timeMs,
        double x, double y, double z,
        double eyeX, double eyeY, double eyeZ,
        float yaw, float pitch,
        double lookX, double lookY, double lookZ,
        double vx, double vy, double vz,
        double speed,
        boolean onGround,
        boolean sprinting,
        String heldItem,
        boolean drawingBow,
        int drawTicks,
        float pull,
        float power,
        int stage,
        boolean hasAmmo,
        int crosshairEntityId,
        List<EntityRow> entities
) {
    /**
     * One nearby entity, as seen from the player's eye position.
     *
     * @param x          entity position, which is at its feet
     * @param aimX       the point the angles below are measured to: the bounding box centre,
     *                   emitted so that {@code yawTo} and {@code pitchTo} can be recomputed
     *                   from this record alone. Aiming at {@code pos} instead would be off in
     *                   pitch by roughly the entity's half height.
     * @param distance   eye to {@code aim} distance, in blocks
     * @param yawTo      absolute yaw, in Minecraft degrees, that would point at {@code aim}
     * @param pitchTo    absolute pitch that would point at {@code aim}
     * @param yawDelta   {@code yawTo} minus the player's current yaw, wrapped to [-180, 180)
     * @param pitchDelta {@code pitchTo} minus the player's current pitch
     */
    record EntityRow(
            int id,
            String type,
            String name,
            boolean living,
            double x, double y, double z,
            double vx, double vy, double vz,
            double aimX, double aimY, double aimZ,
            double distance,
            float yawTo, float pitchTo,
            float yawDelta, float pitchDelta,
            float health, float maxHealth
    ) {}

    /**
     * Serialises this sample as one JSON object.
     *
     * @param kind         record type: {@code sample} for a periodic tick, or {@code nock} /
     *                     {@code loose} / {@code draw_stop} for a discrete bow event
     * @param looseCharge  draw ticks reported by the bow event, or -1 when not applicable
     */
    String toJson(String kind, int looseCharge) {
        var sb = new StringBuilder(256 + entities.size() * 160);
        sb.append("{\"type\":\"").append(kind).append("\",\"tick\":").append(tick)
          .append(",\"t\":").append(timeMs);

        if (looseCharge >= 0) {
            sb.append(",\"charge\":").append(looseCharge)
              .append(",\"chargePower\":");
            num(sb, TelemetryMath.powerForDrawTicks(looseCharge));
        }

        sb.append(",\"player\":{\"pos\":[");
        num(sb, x); sb.append(','); num(sb, y); sb.append(','); num(sb, z);
        sb.append("],\"eye\":[");
        num(sb, eyeX); sb.append(','); num(sb, eyeY); sb.append(','); num(sb, eyeZ);
        sb.append("],\"yaw\":"); num(sb, yaw);
        sb.append(",\"pitch\":"); num(sb, pitch);
        sb.append(",\"look\":[");
        num(sb, lookX); sb.append(','); num(sb, lookY); sb.append(','); num(sb, lookZ);
        sb.append("],\"vel\":[");
        num(sb, vx); sb.append(','); num(sb, vy); sb.append(','); num(sb, vz);
        sb.append("],\"speed\":"); num(sb, speed);
        sb.append(",\"onGround\":").append(onGround)
          .append(",\"sprinting\":").append(sprinting)
          .append(",\"crosshairEntity\":").append(crosshairEntityId)
          .append('}');

        sb.append(",\"bow\":{\"drawing\":").append(drawingBow)
          .append(",\"drawTicks\":").append(drawTicks)
          .append(",\"pull\":"); num(sb, pull);
        sb.append(",\"power\":"); num(sb, power);
        sb.append(",\"stage\":").append(stage)
          .append(",\"hasAmmo\":").append(hasAmmo)
          .append(",\"held\":"); str(sb, heldItem);
        sb.append('}');

        sb.append(",\"entities\":[");
        for (int i = 0; i < entities.size(); i++) {
            if (i > 0) sb.append(',');
            append(sb, entities.get(i));
        }
        sb.append("]}");
        return sb.toString();
    }

    private static void append(StringBuilder sb, EntityRow e) {
        sb.append("{\"id\":").append(e.id())
          .append(",\"type\":"); str(sb, e.type());
        sb.append(",\"name\":"); str(sb, e.name());
        sb.append(",\"living\":").append(e.living())
          .append(",\"pos\":[");
        num(sb, e.x()); sb.append(','); num(sb, e.y()); sb.append(','); num(sb, e.z());
        sb.append("],\"vel\":[");
        num(sb, e.vx()); sb.append(','); num(sb, e.vy()); sb.append(','); num(sb, e.vz());
        sb.append("],\"aim\":[");
        num(sb, e.aimX()); sb.append(','); num(sb, e.aimY()); sb.append(','); num(sb, e.aimZ());
        sb.append("],\"dist\":"); num(sb, e.distance());
        sb.append(",\"yawTo\":"); num(sb, e.yawTo());
        sb.append(",\"pitchTo\":"); num(sb, e.pitchTo());
        sb.append(",\"yawDelta\":"); num(sb, e.yawDelta());
        sb.append(",\"pitchDelta\":"); num(sb, e.pitchDelta());
        if (e.living()) {
            sb.append(",\"health\":"); num(sb, e.health());
            sb.append(",\"maxHealth\":"); num(sb, e.maxHealth());
        }
        sb.append('}');
    }

    /** Appends a number rounded to three decimals, substituting 0 for NaN and infinities. */
    private static void num(StringBuilder sb, double v) {
        if (!Double.isFinite(v)) {
            sb.append('0');
            return;
        }
        sb.append(Math.round(v * 1000.0D) / 1000.0D);
    }

    private static void str(StringBuilder sb, String v) {
        if (v == null) {
            sb.append("null");
            return;
        }
        sb.append('"');
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            switch (c) {
                case '"'  -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20)
                        sb.append(String.format("\\u%04x", (int) c));
                    else
                        sb.append(c);
                }
            }
        }
        sb.append('"');
    }
}
