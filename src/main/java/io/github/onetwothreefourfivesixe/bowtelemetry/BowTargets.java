package io.github.onetwothreefourfivesixe.bowtelemetry;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The {@code /bowtarget} command, which chooses what bow control may shoot at.
 * <p>
 * It is a client command: it runs in this game only, using what the client can see, so it works the
 * same in a hosted world and on a server. Everything here runs on the client thread.
 */
final class BowTargets {
    private static final double LOOK_RANGE = 64.0D;

    /** Either one entity, followed across respawns by its UUID, or every entity of a type. */
    private record Selection(UUID uuid, EntityType<?> type, Component name) {}

    private static Selection selected;

    private BowTargets() {}

    static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("bowtarget")
                .executes(context -> show(context.getSource()))
                .then(Commands.literal("look").executes(context -> selectLookedAt(context.getSource())))
                .then(Commands.literal("player")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                        playerNames(), builder))
                                .executes(BowTargets::selectPlayer)))
                .then(Commands.literal("type")
                        .then(Commands.argument("type", IdentifierArgument.id())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(
                                        BuiltInRegistries.ENTITY_TYPE.keySet(), builder))
                                .executes(BowTargets::selectType)))
                .then(Commands.literal("clear").executes(context -> clear(context.getSource()))));
    }

    /** A selection belongs to one world or server. */
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        selected = null;
    }

    /** IDs of the chosen entities that this client can see, or {@code null} if nothing has been chosen. */
    static List<Integer> idsIn(ClientLevel level) {
        var chosen = selected;
        if (chosen == null)
            return null;
        if (chosen.uuid() != null) {
            var entity = level.getEntity(chosen.uuid());
            return entity == null ? List.of() : List.of(entity.getId());
        }
        var self = Minecraft.getInstance().player;
        var ids = new ArrayList<Integer>();
        for (Entity entity : level.entitiesForRendering())
            if (entity.getType() == chosen.type() && entity != self && entity instanceof LivingEntity)
                ids.add(entity.getId());
        return ids;
    }

    private static List<String> playerNames() {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null)
            return List.of();
        return minecraft.level.players().stream()
                .filter(player -> player != minecraft.player)
                .map(player -> player.getGameProfile().name())
                .toList();
    }

    private static int selectLookedAt(CommandSourceStack source) {
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player == null)
            return 0;
        var hit = ProjectileUtil.getHitResultOnViewVector(
                player, entity -> entity instanceof LivingEntity && entity.isAlive() && !entity.isSpectator(), LOOK_RANGE);
        if (!(hit instanceof EntityHitResult entityHit)) {
            source.sendFailure(Component.literal("You are not looking at a mob or player within " + (int) LOOK_RANGE + " blocks"));
            return 0;
        }
        var entity = entityHit.getEntity();
        return choose(source, new Selection(entity.getUUID(), null, entity.getDisplayName()));
    }

    private static int selectPlayer(CommandContext<CommandSourceStack> context) {
        var name = StringArgumentType.getString(context, "name");
        var minecraft = Minecraft.getInstance();
        var match = minecraft.level == null ? null : minecraft.level.players().stream()
                .filter(player -> player != minecraft.player && player.getGameProfile().name().equalsIgnoreCase(name))
                .findFirst().orElse(null);
        if (match == null) {
            context.getSource().sendFailure(Component.literal("No other player called " + name + " is in view distance"));
            return 0;
        }
        return choose(context.getSource(), new Selection(match.getUUID(), null, match.getDisplayName()));
    }

    private static int selectType(CommandContext<CommandSourceStack> context) {
        var id = IdentifierArgument.getId(context, "type");
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        if (type == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
            context.getSource().sendFailure(Component.literal("Unknown entity type " + id));
            return 0;
        }
        return choose(context.getSource(), new Selection(null, type, Component.literal("every ").append(type.getDescription())));
    }

    private static int choose(CommandSourceStack source, Selection selection) {
        selected = selection;
        source.sendSuccess(() -> Component.literal("Bow target: ").append(selection.name()), false);
        return 1;
    }

    private static int clear(CommandSourceStack source) {
        selected = null;
        source.sendSuccess(() -> Component.literal("Bow target cleared: the program chooses again"), false);
        return 1;
    }

    private static int show(CommandSourceStack source) {
        var chosen = selected;
        source.sendSuccess(() -> chosen == null
                ? Component.literal("No bow target set: the program chooses")
                : Component.literal("Bow target: ").append(chosen.name()), false);
        return chosen == null ? 0 : 1;
    }
}
