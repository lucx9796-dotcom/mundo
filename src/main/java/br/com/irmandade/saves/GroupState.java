package br.com.irmandade.saves;

import br.com.irmandade.saves.core.WeatherCycle;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundChangeDifficultyPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRules;
import xyz.nucleoid.fantasy.RuntimeLevelConfig;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;

/**
 * Gamerules, dificuldade e clima de cada grupo. Só a thread do servidor usa.
 * Na primeira abertura os valores são copiados do principal; depois são independentes.
 */
public final class GroupState {
    private static final Map<String, GroupState> ACTIVE = new HashMap<>();

    private final String group;
    private final List<RuntimeLevelConfig> configs = new ArrayList<>();
    private final Random random = new Random();
    private final WeatherCycle weather = new WeatherCycle(random);
    private Difficulty difficulty;

    private GroupState(String group) { this.group = group; }

    public static GroupState of(String group) { return ACTIVE.get(group); }

    static GroupState create(MinecraftServer server, String group) {
        GroupState s = new GroupState(group);
        try {
            Properties d = SavesMod.store().settings(group, "difficulty");
            s.difficulty = d.containsKey("difficulty") ? Difficulty.valueOf(d.getProperty("difficulty")) : server.overworld().getDifficulty();
            s.weather.read(SavesMod.store().settings(group, "weather"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ACTIVE.put(group, s);
        return s;
    }

    static void remove(String group) { ACTIVE.remove(group); }

    void configure(RuntimeLevelConfig config) {
        configs.add(config);
        config.setMirrorOverworldGameRules(false).setMirrorOverworldDifficulty(false).setDifficulty(difficulty);
    }

    /** Depois de abrir os mundos: aplica as gamerules gravadas (ou as do principal). */
    void applyRules(MinecraftServer server, List<ServerLevel> levels) {
        try {
            Properties p = SavesMod.store().settings(group, "gamerules");
            if (p.isEmpty()) {
                GameRules main = server.getGameRules();
                main.availableRules().forEach(r -> p.setProperty(r.id(), text(main, r)));
                SavesMod.store().saveSettings(group, "gamerules", p);
            }
            for (String id : p.stringPropertyNames()) {
                GameRule<?> rule = rule(id);
                if (rule == null) SavesMod.LOG.warn("Grupo {}: gamerule desconhecida ignorada: {}", group, id);
                else levels.forEach(l -> apply(l.getGameRules(), rule, p.getProperty(id)));
            }
            saveDifficultyAndWeather();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static GameRule<?> rule(String name) {
        return BuiltInRegistries.GAME_RULE.stream()
                .filter(r -> r.id().equals(name) || String.valueOf(BuiltInRegistries.GAME_RULE.getKey(r)).equals(name))
                .findFirst().orElse(null);
    }

    private static <T> String text(GameRules rules, GameRule<T> rule) { return rules.getAsString(rule); }

    private static <T> boolean apply(GameRules rules, GameRule<T> rule, String value) {
        var parsed = rule.deserialize(value);
        if (!parsed.isSuccess()) return false;
        rules.set(rule, parsed.getOrThrow(), null);   // null: não propaga para o servidor inteiro
        return true;
    }

    String query(List<ServerLevel> levels, GameRule<?> rule) { return text(levels.getFirst().getGameRules(), rule); }

    boolean setRule(List<ServerLevel> levels, GameRule<?> rule, String value) throws IOException {
        for (ServerLevel l : levels) if (!apply(l.getGameRules(), rule, value)) return false;
        Properties p = SavesMod.store().settings(group, "gamerules");
        p.setProperty(rule.id(), value);
        SavesMod.store().saveSettings(group, "gamerules", p);
        return true;
    }

    public Difficulty difficulty() { return difficulty; }

    void setDifficulty(List<ServerLevel> levels, Difficulty next) throws IOException {
        difficulty = next;
        configs.forEach(c -> c.setDifficulty(next));
        for (ServerLevel l : levels)
            for (ServerPlayer p : l.players()) p.connection.send(new ClientboundChangeDifficultyPacket(next, false));
        saveDifficultyAndWeather();
    }

    public WeatherCycle weather() { return weather; }

    void setWeather(WeatherCycle.Sky sky, int ticks) throws IOException {
        weather.set(sky, ticks, random);
        saveDifficultyAndWeather();
    }

    /** Chamado no lugar do ciclo vanilla, no overworld do grupo. */
    public void tickWeather(ServerLevel level) {
        boolean wasRaining = level.isRaining();
        float rain = weather.rain(), thunder = weather.thunder();
        weather.tick(level.getGameRules().get(GameRules.ADVANCE_WEATHER), random);
        level.setRainLevel(weather.rain());
        level.setThunderLevel(weather.thunder());
        if (wasRaining != level.isRaining())
            send(level, new ClientboundGameEventPacket(wasRaining ? ClientboundGameEventPacket.STOP_RAINING : ClientboundGameEventPacket.START_RAINING, 0));
        if (rain != weather.rain()) send(level, new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, weather.rain()));
        if (thunder != weather.thunder()) send(level, new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, weather.thunder()));
    }

    /** Dormir limpa só o clima do grupo. */
    public void wakeUp() { weather.set(WeatherCycle.Sky.CLEAR, 0, random); }

    private static void send(ServerLevel level, ClientboundGameEventPacket packet) {
        level.players().forEach(p -> p.connection.send(packet));
    }

    void saveDifficultyAndWeather() throws IOException {
        Properties d = new Properties(), w = new Properties();
        d.setProperty("difficulty", difficulty.name());
        weather.write(w);
        SavesMod.store().saveSettings(group, "difficulty", d);
        SavesMod.store().saveSettings(group, "weather", w);
    }

    static void saveAll() {
        ACTIVE.values().forEach(s -> {
            try { s.saveDifficultyAndWeather(); }
            catch (IOException e) { SavesMod.LOG.error("Falha ao salvar o estado de {}", s.group, e); }
        });
    }
}
