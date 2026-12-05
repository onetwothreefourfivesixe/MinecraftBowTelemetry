package com.example.examplemod.telemetry;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The {@code /bowtarget} command, which chooses what bow control may shoot at.
 * <p>
 * Commands run on the single-player world's server thread, and {@link BowBridge} reads the
 * selection on the client thread. Both are in the same game, so a volatile field is enough.
 */
final class BowTargets {
    private static final double LOOK_RANGE = 64.0D;

    /** The chosen entities, or {@code null} to let the program choose. Never modified, only replaced. */
    private static volatile Set<UUID> selected;

    private BowTargets() {}

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("bowtarget")
                .executes(context -> show(context.getSource()))
                .then(Commands.literal("set")
                        .then(Commands.argument("targets", EntityArgument.entities())
                                .executes(context -> select(context.getSource(), EntityArgument.getEntities(context, "targets")))))
                .then(Commands.literal("look").executes(context -> selectLookedAt(context.getSource())))
                .then(Commands.literal("clear").executes(context -> clear(context.getSource()))));
    }

    /** A selection belongs to one world. */
    static void onServerStopped(ServerStoppedEvent event) {
        selected = null;
    }

    /** IDs of the chosen entities loaded in {@code level}, or {@code null} if nothing has been chosen. */
    static List<Integer> idsIn(Level level) {
        var chosen = selected;
        if (chosen == null)
            return null;
        return chosen.stream().map(level::getEntity).filter(entity -> entity != null).map(Entity::getId).sorted().toList();
    }

    private static int select(CommandSourceStack source, Collection<? extends Entity> entities) {
        var shooter = source.getPlayer();
        var targets = entities.stream()
                .filter(entity -> entity instanceof LivingEntity && entity.isAlive() && entity != shooter)
                .toList();
        if (targets.isEmpty()) {
            source.sendFailure(Component.literal("No living targets in that selection (you can't target yourself)"));
            return 0;
        }

        selected = targets.stream().map(Entity::getUUID).collect(Collectors.toUnmodifiableSet());
        source.sendSuccess(() -> targets.size() == 1
                ? Component.literal("Bow target: ").append(targets.getFirst().getDisplayName())
                : Component.literal("Bow targets: " + targets.size() + " entities"), false);
        return targets.size();
    }

    private static int selectLookedAt(CommandSourceStack source) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var hit = ProjectileUtil.getHitResultOnViewVector(
                player, entity -> entity instanceof LivingEntity && entity.isAlive() && !entity.isSpectator(), LOOK_RANGE);
        if (hit instanceof EntityHitResult entityHit)
            return select(source, List.of(entityHit.getEntity()));
        source.sendFailure(Component.literal("You are not looking at a mob or player within " + (int) LOOK_RANGE + " blocks"));
        return 0;
    }

    private static int clear(CommandSourceStack source) {
        selected = null;
        source.sendSuccess(() -> Component.literal("Bow target cleared: the program chooses again"), false);
        return 1;
    }

    private static int show(CommandSourceStack source) {
        var chosen = selected;
        if (chosen == null) {
            source.sendSuccess(() -> Component.literal("No bow target set: the program chooses"), false);
            return 0;
        }
        var level = source.getLevel();
        var alive = chosen.stream().map(level::getEntity).filter(entity -> entity != null && entity.isAlive()).toList();
        source.sendSuccess(() -> alive.size() == 1
                ? Component.literal("Bow target: ").append(alive.getFirst().getDisplayName())
                : Component.literal("Bow targets: " + alive.size() + " of " + chosen.size() + " alive and loaded"), false);
        return alive.size();
    }
}
