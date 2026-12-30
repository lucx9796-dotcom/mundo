package br.com.irmandade.saves;

import br.com.irmandade.saves.core.WeatherCycle;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.gamerules.GameRule;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/** Dentro de um grupo, /gamerule, /difficulty e /weather substituem o vanilla e nunca tocam o principal. */
final class GroupCommands {
    private GroupCommands() {}

    static boolean handles(String root) {
        return root.equals("gamerule") || root.equals("difficulty") || root.equals("weather");
    }

    static int run(String root, String group, CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        GroupState state = GroupState.of(group);
        if (state == null) return fail(src, "Grupo descarregado: " + group);
        List<ServerLevel> levels = Worlds.levels(src.getServer(), group);
        List<String> literals = ctx.getNodes().stream().map(n -> n.getNode().getName()).toList();
        String last = literals.getLast();
        try {
            switch (root) {
                case "gamerule" -> {
                    boolean setting = last.equals("value");
                    String name = literals.get(literals.size() - (setting ? 2 : 1));
                    GameRule<?> rule = GroupState.rule(name);
                    if (rule == null) return fail(src, "Gamerule não reconhecida: " + name);
                    if (setting && !state.setRule(levels, rule, String.valueOf(ctx.getArgument("value", Object.class))))
                        return fail(src, "Valor inválido.");
                    return ok(src, group + ": " + rule.id() + " = " + state.query(levels, rule), setting);
                }
                case "difficulty" -> {
                    if (literals.size() > 1 && last.matches("peaceful|easy|normal|hard")) {
                        state.setDifficulty(levels, Difficulty.valueOf(last.toUpperCase(Locale.ROOT)));
                        return ok(src, group + ": dificuldade = " + last, true);
                    }
                    return ok(src, group + ": dificuldade = " + state.difficulty().name().toLowerCase(Locale.ROOT), false);
                }
                default -> {
                    boolean timed = last.equals("duration");
                    String sky = literals.get(literals.size() - (timed ? 2 : 1));
                    state.setWeather(WeatherCycle.Sky.valueOf(sky.toUpperCase(Locale.ROOT)),
                            timed ? ctx.getArgument("duration", Integer.class) : 0);
                    return ok(src, group + ": clima = " + sky, true);
                }
            }
        } catch (IOException e) {
            SavesMod.LOG.error("Falha em /{} no grupo {}", root, group, e);
            return fail(src, "Falha ao salvar: " + e.getMessage());
        }
    }

    private static int ok(CommandSourceStack src, String text, boolean broadcast) {
        src.sendSuccess(() -> Component.literal(text), broadcast);
        return 1;
    }

    private static int fail(CommandSourceStack src, String text) {
        src.sendFailure(Component.literal(text));
        return 0;
    }
}
