package io.github.onetwothreefourfivesixe.bowtelemetry;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BowItem;
import net.minecraftforge.event.TickEvent;
import org.slf4j.Logger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Lets a program on this computer aim and shoot the bow, for testing a trained policy.
 * <p>
 * The mod connects <em>out</em> to a server on 127.0.0.1, so the game never opens a port. After
 * every client tick it sends one JSON line, and before the next tick it applies the reply:
 * <pre>
 *   game to program:  {"late":0,"targets":[142],"sample":{...same format as a recorded sample...}}
 *   program to game:  TICK YAW_TURN PITCH_TURN HOLD      for example: 1234 2.5 -0.8 1
 * </pre>
 * TICK echoes the sample being answered, the turns are degrees, and HOLD is 1 to keep the bow
 * drawn or 0 to let go. {@code late} counts ticks whose reply did not arrive in time.
 * {@code targets} holds the entity IDs chosen with {@code /bowtarget}, and is left out if none were.
 * <p>
 * It only runs in a world hosted by this game, or on a server at a private address: this computer
 * or the local network, so a server the player runs. Never on a public server. It also needs a bow
 * in hand and no screen open. Everything except the two socket threads runs on the client thread.
 */
final class BowBridge {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final float MAX_TURN = 45.0F;
    private static final int CONNECT_TIMEOUT_MS = 2000;
    /** How long a tick may wait for its reply. Normally it has been waiting for most of 50 ms already. */
    private static final long REPLY_WAIT_MS = 10L;

    private record Reply(long tick, float yaw, float pitch, boolean hold) {}

    private static BowBridge active;

    private final BlockingQueue<String> outgoing = new ArrayBlockingQueue<>(8);
    private final BlockingQueue<Reply> replies = new ArrayBlockingQueue<>(64);
    private volatile Socket socket;
    private volatile boolean connected;
    private volatile String closedBecause;

    // Client thread only.
    private boolean announced;
    private boolean holding;
    private long awaitingTick = -1L;
    private long late;

    private BowBridge() {}

    static boolean running() {
        return active != null;
    }

    static void toggle() {
        if (active != null) {
            stop("Bow control stopped");
            return;
        }

        var minecraft = Minecraft.getInstance();
        var refusal = refusal(minecraft);
        if (refusal != null) {
            message(refusal);
            return;
        }

        active = new BowBridge();
        int port = TelemetryConfig.bridgePort;
        message("Bow control connecting to port " + port + "...");
        var bridge = active;
        var thread = new Thread(() -> bridge.run(port), "bowtelemetry-bridge-reader");
        thread.setDaemon(true);
        thread.start();
    }

    /** Why control is not allowed right now, or {@code null} if it is. */
    private static String refusal(Minecraft minecraft) {
        if (minecraft.player == null || !(minecraft.getSingleplayerServer() != null || onPrivateServer(minecraft)))
            return "Bow control only works in a world you host or on a server on your own network";
        if (minecraft.options.toggleUse().get())
            return "Bow control needs Use Item set to Hold in the control settings";
        return null;
    }

    /** Whether the server's real address is this computer or the local network, not the internet. */
    private static boolean onPrivateServer(Minecraft minecraft) {
        var listener = minecraft.getConnection();
        if (listener == null || !(listener.getConnection().getRemoteAddress() instanceof InetSocketAddress socket))
            return false;
        var address = socket.getAddress();
        return address != null && (address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress());
    }

    private static void stop(String reason) {
        var bridge = active;
        active = null;
        if (bridge == null)
            return;
        if (bridge.holding)
            Minecraft.getInstance().options.keyUse.setDown(false);
        bridge.close(reason);
        LOGGER.info("{} ({} late replies)", reason, bridge.late);
        message(reason);
    }

    /** Applies the reply to the previous tick's sample, before the game handles key presses. */
    static void onClientTickPre(TickEvent.ClientTickEvent.Pre event) {
        var bridge = active;
        if (bridge == null)
            return;

        var minecraft = Minecraft.getInstance();
        if (bridge.closedBecause != null) {
            stop(bridge.closedBecause);
            return;
        }
        var refusal = refusal(minecraft);
        if (refusal != null) {
            stop(refusal);
            return;
        }
        if (!bridge.connected)
            return;
        if (!bridge.announced) {
            bridge.announced = true;
            message("Bow control connected");
        }

        var player = minecraft.player;
        if (!controllable(minecraft, player)) {
            bridge.letGo(minecraft);
            bridge.awaitingTick = -1L;
            return;
        }
        if (bridge.awaitingTick < 0L)
            return;

        var reply = bridge.replyFor(bridge.awaitingTick);
        bridge.awaitingTick = -1L;
        if (reply == null) {
            // No answer in time: keep the bow as it is and don't turn.
            bridge.late++;
            return;
        }

        player.setYRot(player.getYRot() + reply.yaw());
        player.setXRot(Mth.clamp(player.getXRot() + reply.pitch(), -90.0F, 90.0F));
        if (reply.hold()) {
            minecraft.options.keyUse.setDown(true);
            bridge.holding = true;
        } else {
            bridge.letGo(minecraft);
        }
    }

    /** Sends the state after a tick. Called from {@link TelemetryRecorder#onClientTick}. */
    static void afterTick(Minecraft minecraft, LocalPlayer player, long tick) {
        var bridge = active;
        if (bridge == null || !bridge.connected || !controllable(minecraft, player))
            return;

        // Living entities only: dropped items and orbs could otherwise crowd out the target.
        var sample = TelemetryRecorder.collect(minecraft, player, true);
        var targets = BowTargets.idsIn(minecraft.level);
        var line = "{\"late\":" + bridge.late + (targets == null ? "" : ",\"targets\":" + targets) + ",\"sample\":" + sample.toJson("sample", -1) + "}";
        if (bridge.outgoing.offer(line))
            bridge.awaitingTick = tick;
        else
            bridge.late++;
    }

    private static boolean controllable(Minecraft minecraft, LocalPlayer player) {
        return player != null && player.isAlive() && !minecraft.isPaused() && minecraft.gui.screen() == null
                && player.getMainHandItem().getItem() instanceof BowItem;
    }

    private void letGo(Minecraft minecraft) {
        if (holding)
            minecraft.options.keyUse.setDown(false);
        holding = false;
    }

    private Reply replyFor(long tick) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(REPLY_WAIT_MS);
        try {
            while (true) {
                var reply = replies.poll(Math.max(0L, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                if (reply == null || reply.tick() == tick)
                    return reply;
                // An answer to an older sample that missed its tick: drop it.
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    // ---- socket threads -------------------------------------------------

    private void run(int port) {
        try (var s = new Socket()) {
            socket = s;
            s.setTcpNoDelay(true);
            s.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port), CONNECT_TIMEOUT_MS);

            var writer = new Thread(() -> write(s), "bowtelemetry-bridge-writer");
            writer.setDaemon(true);
            writer.start();
            connected = true;

            var in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII));
            String line;
            while (closedBecause == null && (line = in.readLine()) != null) {
                var reply = parse(line);
                if (reply == null) {
                    close("Bow control stopped: bad reply from the program");
                    return;
                }
                if (!replies.offer(reply)) {
                    replies.clear();
                    replies.offer(reply);
                }
            }
            close("Bow control stopped: the program disconnected");
        } catch (IOException e) {
            close(connected ? "Bow control stopped: the program disconnected"
                    : "Bow control could not connect. Is the Python program running?");
        }
    }

    private void write(Socket s) {
        try {
            var out = s.getOutputStream();
            while (closedBecause == null) {
                var line = outgoing.poll(200L, TimeUnit.MILLISECONDS);
                if (line == null)
                    continue;
                out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        } catch (IOException e) {
            close("Bow control stopped: the program disconnected");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Parses {@code TICK YAW PITCH HOLD}, or returns {@code null} if the line is not valid. */
    private static Reply parse(String line) {
        var parts = line.trim().split(" ");
        if (parts.length != 4)
            return null;
        try {
            float yaw = Float.parseFloat(parts[1]);
            float pitch = Float.parseFloat(parts[2]);
            if (!Float.isFinite(yaw) || !Float.isFinite(pitch))
                return null;
            return new Reply(Long.parseLong(parts[0]), Mth.clamp(yaw, -MAX_TURN, MAX_TURN),
                    Mth.clamp(pitch, -MAX_TURN, MAX_TURN), parts[3].equals("1"));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Safe from any thread. The first reason given is the one shown to the player. */
    private synchronized void close(String reason) {
        if (closedBecause == null)
            closedBecause = reason;
        var s = socket;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
                // Already closing.
            }
        }
    }

    private static void message(String text) {
        Minecraft.getInstance().gui.hud.setOverlayMessage(Component.literal(text), false);
    }
}
