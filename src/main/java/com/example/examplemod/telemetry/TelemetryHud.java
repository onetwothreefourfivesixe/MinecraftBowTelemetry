package com.example.examplemod.telemetry;

import com.example.examplemod.ExampleMod;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.gui.overlay.ForgeLayer;
import net.minecraftforge.client.gui.overlay.ForgeLayeredDraw;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Draws the live telemetry readout in the top-left corner.
 * <p>
 * Added to {@link ForgeLayeredDraw#POST_SLEEP_STACK}, which already carries vanilla's
 * "is the HUD hidden" condition, so F1 hides this overlay too.
 */
public final class TelemetryHud implements ForgeLayer {
    private static final Identifier LAYER_ID =
            Identifier.fromNamespaceAndPath(ExampleMod.MODID, "telemetry_hud");

    private static final int MARGIN = 4;
    private static final int PADDING = 3;
    private static final int LINE_HEIGHT = 10;
    private static final int BACKGROUND = 0xA0100010;
    private static final int TEXT = 0xFFE0E0E0;
    private static final int TEXT_RECORDING = 0xFFFF6060;
    private static final int TEXT_IDLE = 0xFF909090;

    /** How many of the nearest entities to list. The rest are summarised as a count. */
    private static final int LISTED_ENTITIES = 5;

    public static void addLayer(AddGuiOverlayLayersEvent event) {
        event.getLayeredDraw().add(ForgeLayeredDraw.POST_SLEEP_STACK, LAYER_ID, new TelemetryHud());
    }

    @Override
    public void extract(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        if (!TelemetryRecorder.hudVisible())
            return;

        var minecraft = Minecraft.getInstance();
        var sample = TelemetryRecorder.latest();
        if (minecraft.player == null || sample == null)
            return;

        var lines = buildLines(sample);

        var font = minecraft.font;
        int width = 0;
        for (String line : lines)
            width = Math.max(width, font.width(line));

        int height = lines.size() * LINE_HEIGHT;
        graphics.fill(MARGIN, MARGIN,
                MARGIN + width + PADDING * 2,
                MARGIN + height + PADDING * 2 - 2,
                BACKGROUND);

        int y = MARGIN + PADDING;
        for (int i = 0; i < lines.size(); i++) {
            int colour = i == 0
                    ? (TelemetryRecorder.capturing() ? TEXT_RECORDING : TEXT_IDLE)
                    : TEXT;
            graphics.text(font, lines.get(i), MARGIN + PADDING, y, colour, true);
            y += LINE_HEIGHT;
        }
    }

    private static List<String> buildLines(TelemetrySample sample) {
        var lines = new ArrayList<String>(12);

        if (TelemetryRecorder.capturing()) {
            long dropped = TelemetryRecorder.droppedCount();
            lines.add(String.format(Locale.ROOT, "REC  %d samples%s",
                    TelemetryRecorder.writtenCount(),
                    dropped > 0 ? "  (" + dropped + " dropped)" : ""));
        } else {
            lines.add("IDLE  [O] record   [K] hide");
        }

        lines.add(String.format(Locale.ROOT, "pos   %.2f  %.2f  %.2f", sample.x(), sample.y(), sample.z()));
        lines.add(String.format(Locale.ROOT, "look  yaw %.1f   pitch %.1f", sample.yaw(), sample.pitch()));
        lines.add(String.format(Locale.ROOT, "vel   %.3f b/t", sample.speed()));

        if (sample.drawingBow()) {
            lines.add(String.format(Locale.ROOT, "bow   draw %2dt  pull %.2f  pow %.3f  stage %d",
                    sample.drawTicks(), sample.pull(), sample.power(), sample.stage()));
        } else {
            lines.add("bow   not drawing" + (sample.hasAmmo() ? "" : " (no arrows)"));
        }

        int lastCharge = TelemetryRecorder.lastShotCharge();
        if (lastCharge >= 0) {
            lines.add(String.format(Locale.ROOT, "shot  charge %dt  power %.3f",
                    lastCharge, TelemetryRecorder.lastShotPower()));
        }

        var entities = sample.entities();
        lines.add(String.format(Locale.ROOT, "near  %d within %.0f blocks",
                entities.size(), TelemetryConfig.scanRadius));

        int shown = Math.min(entities.size(), LISTED_ENTITIES);
        for (int i = 0; i < shown; i++) {
            var entity = entities.get(i);
            lines.add(String.format(Locale.ROOT, "  %-18s %5.1fm  dy %6.1f  dp %5.1f",
                    shortName(entity.type()), entity.distance(),
                    entity.yawDelta(), entity.pitchDelta()));
        }
        if (entities.size() > shown)
            lines.add(String.format(Locale.ROOT, "  ... and %d more", entities.size() - shown));

        return lines;
    }

    /** Trims "minecraft:zombie" down to "zombie", but keeps other namespaces intact. */
    private static String shortName(String id) {
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }
}
