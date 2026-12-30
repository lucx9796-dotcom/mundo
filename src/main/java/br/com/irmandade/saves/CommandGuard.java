package br.com.irmandade.saves;

import br.com.irmandade.saves.core.Boundary;
import br.com.irmandade.saves.core.Executors;
import br.com.irmandade.saves.core.Groups;
import br.com.irmandade.saves.core.Scopes;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.RedirectModifier;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Field;
import java.util.*;

/**
 * Envolve os executores do Brigadier (inclusive os usados por funções) para saber qual comando está
 * resolvendo seletores, e roda cada comando no contexto de estado do grupo onde ele executa.
 */
public final class CommandGuard {
    private record Active(Boundary.Kind kind, CommandSourceStack source) {}
    private static Active active;

    private CommandGuard() {}

    public static boolean allows(Entity target) {
        Active a = active;
        if (a == null) return true;
        Entity actor = a.source.getEntity();
        boolean mayCross = a.kind == Boundary.Kind.CROSS_WITH_PERMISSION && Commands.hasPermission(
                SavesConfig.crossNeedsAdmin ? CommandPermissionLevels.LEVEL_ADMINS : CommandPermissionLevels.LEVEL_GAMEMASTERS).test(a.source);
        return Boundary.allows(a.kind, actor == null ? null : SavesMod.groupOf(actor.level()),
                SavesMod.groupOf(a.source.getLevel()), SavesMod.groupOf(target.level()), mayCross);
    }

    private static Boundary.Kind kind(String root) {
        if (root.equals("teleport") || root.equals("tp")) return Boundary.Kind.TELEPORT;
        if (root.equals("give") || root.equals("effect")) return Boundary.Kind.CROSS_WITH_PERMISSION;
        return SavesConfig.isolated.contains(root) ? Boundary.Kind.ISOLATED : null;
    }

    public static void wrap(CommandDispatcher<CommandSourceStack> dispatcher) {
        try {
            Field command = CommandNode.class.getDeclaredField("command");
            Field modifier = CommandNode.class.getDeclaredField("modifier");
            command.setAccessible(true);
            modifier.setAccessible(true);
            Set<CommandNode<CommandSourceStack>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            for (CommandNode<CommandSourceStack> root : dispatcher.getRoot().getChildren())
                wrap(root, root.getName(), command, modifier, seen);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Brigadier mudou; sem a guarda o isolamento não é garantido", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static void wrap(CommandNode<CommandSourceStack> node, String root, Field command, Field modifier,
                             Set<CommandNode<CommandSourceStack>> seen) throws ReflectiveOperationException {
        if (!seen.add(node)) return;
        Command<CommandSourceStack> original = node.getCommand();
        if (original != null && !Executors.isSpecial(original, Executors.VANILLA_PACKAGE)) command.set(node, (Command<CommandSourceStack>) ctx -> {
            if (root.equals("setworldspawn") && !SavesMod.groupOf(ctx.getSource().getLevel()).equals(Groups.MAIN))
                throw new SimpleCommandExceptionType(Component.literal("Neste grupo use /world setspawn.")).create();
            String group = SavesMod.groupOf(ctx.getSource().getLevel());
            if (!group.equals(Groups.MAIN) && GroupCommands.handles(root)) return GroupCommands.run(root, group, ctx);
            return guarded(kind(root), ctx.getSource(), () -> original.run(ctx));
        });
        RedirectModifier<CommandSourceStack> redirect = node.getRedirectModifier();
        // "execute as/at": os alvos do próprio execute também não atravessam grupos
        if (redirect != null && root.equals("execute") && !Executors.isSpecial(redirect, Executors.VANILLA_PACKAGE)) modifier.set(node, (RedirectModifier<CommandSourceStack>) ctx ->
                guarded(Boundary.Kind.ISOLATED, ctx.getSource(), () -> redirect.apply(ctx)));
        for (CommandNode<CommandSourceStack> child : node.getChildren()) wrap(child, root, command, modifier, seen);
    }

    private interface Body<T> { T run() throws CommandSyntaxException; }

    private static <T> T guarded(Boundary.Kind kind, CommandSourceStack source, Body<T> body) throws CommandSyntaxException {
        Active previous = active;
        active = kind == null ? previous : new Active(kind, source);
        CommandSyntaxException[] failure = new CommandSyntaxException[1];
        try {
            T result = Scopes.call(SavesMod.groupOf(source.getLevel()), () -> {
                try { return body.run(); } catch (CommandSyntaxException e) { failure[0] = e; return null; }
            });
            if (failure[0] != null) throw failure[0];
            return result;
        } finally {
            active = previous;
        }
    }
}
