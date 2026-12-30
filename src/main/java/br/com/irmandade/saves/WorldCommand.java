package br.com.irmandade.saves;

import br.com.irmandade.saves.api.PerGroup;
import br.com.irmandade.saves.core.Groups;
import br.com.irmandade.saves.core.Importer;
import br.com.irmandade.saves.core.Store;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.LongArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

/** /world list | info | create | import | load | unload | save | delete | tp | setspawn */
final class WorldCommand {
    private WorldCommand() {}

    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("world").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("list").executes(WorldCommand::list))
                .then(Commands.literal("tp").then(group()
                        .executes(c -> tp(c, List.of(c.getSource().getPlayerOrException())))
                        .then(Commands.argument("jogadores", EntityArgument.players())
                                .executes(c -> tp(c, EntityArgument.getPlayers(c, "jogadores"))))))
                .then(Commands.literal("create").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS)).then(Commands.argument("id", StringArgument.word())
                        .executes(c -> create(c, ThreadLocalRandom.current().nextLong(), "minecraft:normal"))
                        .then(Commands.argument("seed", LongArgument.longArg())
                                .executes(c -> create(c, LongArgument.getLong(c, "seed"), "minecraft:normal"))
                                .then(Commands.argument("preset", StringArgument.greedyString())
                                        .executes(c -> create(c, LongArgument.getLong(c, "seed"), StringArgument.getString(c, "preset")))))))
                .then(Commands.literal("import").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS)).then(Commands.argument("id", StringArgument.word())
                        .then(Commands.argument("pasta", StringArgument.greedyString()).executes(WorldCommand::importWorld))))
                .then(Commands.literal("info").executes(c -> info(c, SavesMod.groupOf(c.getSource().getLevel())))
                        .then(group().executes(c -> info(c, StringArgument.getString(c, "grupo")))))
                .then(Commands.literal("load").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS)).then(group().executes(c -> lifecycle(c, "load"))))
                .then(Commands.literal("unload").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS)).then(group().executes(c -> lifecycle(c, "unload"))))
                .then(Commands.literal("save").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS)).executes(c -> save(c, SavesMod.groupOf(c.getSource().getLevel())))
                        .then(group().executes(c -> save(c, StringArgument.getString(c, "grupo")))))
                .then(Commands.literal("delete").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS)).then(group()
                        .executes(c -> fail(c.getSource(), "Para confirmar: /world delete " + StringArgument.getString(c, "grupo") + " confirmar"))
                        .then(Commands.literal("confirmar").executes(c -> lifecycle(c, "delete")))))
                .then(Commands.literal("setspawn").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS)).executes(WorldCommand::setSpawn)));
    }

    // Na 26.4 um lambda direto em suggests() derruba o servidor; precisa passar por CustomSuggestion.
    private static SuggestionProvider<CommandSourceStack> groupSuggestions() {
        ServerOnlyCustomSuggestion custom = (server, ctx, b) -> {
            Stream.concat(Stream.of(Groups.MAIN), SavesMod.store().groups().stream().map(Store.Group::id))
                    .filter(id -> id.startsWith(b.getRemaining().toLowerCase(Locale.ROOT)))
                    .forEach(b::suggest);
            return b.buildFuture();
        };
        return custom.toBrigadier();
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> group() {
        return Commands.argument("grupo", StringArgument.word()).suggests(groupSuggestions());
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        StringBuilder sb = new StringBuilder("Grupos: " + Groups.MAIN);
        SavesMod.store().groups().forEach(g -> sb.append(", ").append(g.id()).append(" (seed ").append(g.seed()).append(", ").append(g.preset()).append(')'));
        c.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    private static int tp(CommandContext<CommandSourceStack> c, Collection<ServerPlayer> players) {
        CommandSourceStack src = c.getSource();
        String group = StringArgument.getString(c, "grupo");
        if (!SavesMod.store().exists(group)) return fail(src, "Grupo inexistente: " + group);
        if (!Worlds.isOpen(group) || Lifecycle.busy(group)) return fail(src, "O grupo não está carregado: " + group);
        if (!src.getServer().isDedicatedServer()) return fail(src, "A troca de grupo só é suportada em servidor dedicado.");
        players.forEach(p -> Transfer.queue(p.getUUID(), group));
        src.sendSuccess(() -> Component.literal("Enviando " + players.size() + " jogador(es) para " + group), true);
        return players.size();
    }

    private static int create(CommandContext<CommandSourceStack> c, long seed, String preset) {
        CommandSourceStack src = c.getSource();
        MinecraftServer server = src.getServer();
        String id = StringArgument.getString(c, "id");
        if (!Groups.isValidNewId(id) || SavesMod.store().exists(id)) return fail(src, "Id inválido ou já usado (a-z, 0-9, _).");
        if (occupied(server, id)) return fail(src, "Já existem pastas com esse id; confira-as antes.");
        try {
            Worlds.dimensions(server, preset);   // valida o preset antes de gravar
            register(server, new Store.Group(id, seed, preset, null));
        } catch (Exception e) {
            SavesMod.LOG.error("Falha ao criar {}", id, e);
            return fail(src, "Falha ao criar o grupo: " + e.getMessage());
        }
        src.sendSuccess(() -> Component.literal("Grupo " + id + " criado (seed " + seed + ")."), true);
        return 1;
    }

    private static void register(MinecraftServer server, Store.Group g) throws Exception {
        SavesMod.store().putGroup(g);
        try {
            Worlds.open(server, g);
        } catch (RuntimeException e) {
            // não deixa registrado um grupo que impediria o servidor de subir
            Worlds.close(g.id());
            SavesMod.store().setUnloaded(g.id(), true);
            throw e;
        }
        PerGroup.groupAdded(server, g.id());
    }

    private static boolean occupied(MinecraftServer server, String id) {
        return Files.exists(Worlds.directory(server, id)) || Files.exists(SavesMod.store().groupDir(id));
    }

    private static int lifecycle(CommandContext<CommandSourceStack> c, String action) {
        CommandSourceStack src = c.getSource();
        String id = StringArgument.getString(c, "grupo");
        if (id.equals(Groups.MAIN)) return fail(src, "O grupo principal não pode ser carregado, descarregado nem apagado.");
        if (!SavesMod.store().exists(id)) return fail(src, "Grupo inexistente: " + id);
        if (!src.getServer().isDedicatedServer()) return fail(src, "Só é suportado em servidor dedicado.");
        try {
            if (action.equals("load")) Lifecycle.load(src.getServer(), id);
            else Lifecycle.unload(src, id, action.equals("delete"));
        } catch (Exception e) {
            SavesMod.LOG.error("Falha em {} de {}", action, id, e);
            return fail(src, "Falha: " + e.getMessage());
        }
        src.sendSuccess(() -> Component.literal(action.equals("load") ? "Grupo " + id + " carregado." : "Pedido aceito para " + id + "."), true);
        return 1;
    }

    private static int save(CommandContext<CommandSourceStack> c, String id) {
        CommandSourceStack src = c.getSource();
        if (!SavesMod.store().exists(id)) return fail(src, "Grupo inexistente: " + id);
        try { Lifecycle.save(src.getServer(), id); }
        catch (Exception e) {
            SavesMod.LOG.error("Falha ao salvar {}", id, e);
            return fail(src, "Falha ao salvar: " + e.getMessage());
        }
        src.sendSuccess(() -> Component.literal("Grupo " + id + " salvo."), true);
        return 1;
    }

    private static int info(CommandContext<CommandSourceStack> c, String id) {
        CommandSourceStack src = c.getSource();
        if (!SavesMod.store().exists(id)) return fail(src, "Grupo inexistente: " + id);
        MinecraftServer server = src.getServer();
        long online = server.getPlayerList().getPlayers().stream().filter(p -> SavesMod.groupOf(p.level()).equals(id)).count();
        StringBuilder sb = new StringBuilder(id);
        if (id.equals(Groups.MAIN)) sb.append(": mundo principal; jogadores online ").append(online);
        else {
            Store.Group g = SavesMod.store().group(id);
            GroupState s = GroupState.of(id);
            sb.append(Lifecycle.busy(id) ? ": em operação" : Worlds.isOpen(id) ? ": carregado" : ": descarregado")
                    .append("; seed ").append(g.seed()).append("; preset ").append(g.preset())
                    .append("; online ").append(online).append("; registrados ").append(SavesMod.store().assignedTo(id));
            if (s != null) sb.append("; dificuldade ").append(s.difficulty().name()).append("; clima ").append(s.weather().sky());
        }
        src.sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    /** Roda na thread do servidor: faça com pouca gente online. */
    private static int importWorld(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        MinecraftServer server = src.getServer();
        String id = StringArgument.getString(c, "id");
        if (!Groups.isValidNewId(id) || SavesMod.store().exists(id)) return fail(src, "Id inválido ou já usado (a-z, 0-9, _).");
        try {
            Path source = Path.of(StringArgument.getString(c, "pasta"));
            Path world = server.getWorldPath(LevelResource.ROOT);
            // a seed é lida antes de copiar qualquer coisa
            var data = NbtIo.readCompressed(source.resolve("data/minecraft/world_gen_settings.dat"), NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data");
            long seed = data.getLong("seed").orElseThrow(() -> new IllegalStateException("seed não encontrada na origem"));
            Importer.copy(source, world, world.resolve("dimensions/saves").resolve(id), SavesMod.store().groupDir(id));
            register(server, new Store.Group(id, seed, "minecraft:normal", null));
        } catch (Exception e) {
            SavesMod.LOG.error("Falha ao importar {}", id, e);
            return fail(src, "Falha ao importar: " + e.getMessage());
        }
        src.sendSuccess(() -> Component.literal("Grupo " + id + " importado."), true);
        return 1;
    }

    private static int setSpawn(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        String id = SavesMod.groupOf(src.getLevel());
        if (id.equals(Groups.MAIN) || !src.getLevel().dimension().identifier().getPath().endsWith("/overworld"))
            return fail(src, "Use no overworld de um grupo criado (no principal, /setworldspawn).");
        BlockPos p = BlockPos.containing(src.getPosition());
        Store.Group g = SavesMod.store().group(id);
        try {
            SavesMod.store().putGroup(new Store.Group(id, g.seed(), g.preset(), new int[]{p.getX(), p.getY(), p.getZ()}));
        } catch (Exception e) {
            return fail(src, "Falha ao salvar: " + e.getMessage());
        }
        src.sendSuccess(() -> Component.literal("Spawn do grupo " + id + " definido."), true);
        return 1;
    }

    private static int fail(CommandSourceStack src, String msg) {
        src.sendFailure(Component.literal(msg));
        return 0;
    }
}
