package br.com.irmandade.saves;

import br.com.irmandade.saves.core.*;
import br.com.irmandade.saves.core.Boundary.Kind;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Testes sem dependências (rodam só com o JDK). */
public class CoreTest {
    static int checks;

    static class Cfg { int value = 1; }
    interface Marker {}
    static class Base implements Marker {}
    static class Special extends Base {}
    static class Fake {
        static final Map<String, Integer> MAP = Scopes.map(HashMap::new);
        static final Set<String> SET = Scopes.set(LinkedHashSet::new);
        static boolean flag = false;
        static Cfg cfg = new Cfg();
        static List<String> active = List.of();
        static { Scopes.statics(Fake.class); }
    }

    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }

    static void fails(Path file, ThrowingRunnable r, String what) {
        try { r.run(); } catch (IOException e) { checks++; return; } catch (Exception e) { throw new AssertionError(what, e); }
        throw new AssertionError("deveria falhar: " + what);
    }
    interface ThrowingRunnable { void run() throws Exception; }

    public static void main(String[] args) throws Exception {
        check(Groups.groupOf("minecraft:the_nether").equals(Groups.MAIN), "vanilla é principal");
        check(Groups.groupOf("saves:b/the_end").equals("b"), "grupo da dimensão");
        check(Groups.canonical("saves:b/the_nether").equals("minecraft:the_nether"), "canônica");
        check(Groups.canonical("mod:lua").equals("mod:lua"), "datapack intacta");
        check(!Groups.isValidNewId("../x") && !Groups.isValidNewId(Groups.MAIN) && Groups.isValidNewId("cs_4"), "ids");

        // operador no grupo a tentando atingir b
        check(!Boundary.allows(Kind.TELEPORT, "a", "a", "b", true), "tp não cruza nem para OP");
        check(!Boundary.allows(Kind.ISOLATED, "a", "a", "b", true), "kill não cruza");
        check(!Boundary.allows(Kind.ISOLATED, "a", "b", "b", true), "execute in não contorna");
        check(Boundary.allows(Kind.ISOLATED, null, "b", "b", false), "console com execute in");
        check(Boundary.allows(Kind.ISOLATED, "a", "a", "a", false), "mesmo grupo");
        check(Boundary.allows(Kind.CROSS_WITH_PERMISSION, "a", "a", "b", true), "give com permissão");
        check(!Boundary.allows(Kind.CROSS_WITH_PERMISSION, "a", "a", "b", false), "give sem permissão");

        Fake.MAP.put("x", 1);
        Fake.SET.add("p");
        Fake.flag = true;
        Fake.cfg.value = 9;
        Fake.active = List.of("imdd");
        Scopes.run("b", () -> {
            check(Fake.MAP.isEmpty() && Fake.SET.isEmpty() && !Fake.flag && Fake.cfg.value == 1 && Fake.active.isEmpty(), "grupo novo nasce limpo");
            Fake.MAP.computeIfAbsent("y", k -> 2);
            Fake.cfg.value = 5;
            Scopes.run(Groups.MAIN, () -> check(Fake.cfg.value == 9 && Fake.flag, "contexto aninhado"));
            check(Fake.cfg.value == 5, "volta do aninhado");
        });
        check(Fake.MAP.equals(Map.of("x", 1)) && Fake.flag && Fake.cfg.value == 9 && Fake.active.equals(List.of("imdd")), "principal intacto");
        Scopes.run("b", () -> check(Fake.MAP.get("y") == 2 && Fake.cfg.value == 5, "estado de b persiste"));
        try { Scopes.run("b", () -> { throw new IllegalStateException(); }); } catch (IllegalStateException ignored) {}
        check(Scopes.current().equals(Groups.MAIN), "exceção restaura o contexto");

        Path tmp = Files.createTempDirectory("saves");
        Path dir = tmp.resolve("world/saves_groups");
        Store s = Store.open(dir);
        UUID p = UUID.randomUUID();
        fails(dir, () -> s.assign(p, "nao_existe"), "grupo inexistente");
        s.putGroup(new Store.Group("b", -42L, "minecraft:flat", new int[]{1, 2, 3}));
        s.assign(p, "b");
        Store again = Store.open(dir);
        check(again.groupOfPlayer(p).equals("b") && again.group("b").seed() == -42L && again.group("b").spawn()[2] == 3, "persistência");
        check(again.groupOfPlayer(UUID.randomUUID()).equals(Groups.MAIN), "padrão é principal");
        s.saveClocks("b", Map.of("minecraft:overworld", 18000L));
        check(s.clocks("b").get("minecraft:overworld") == 18000L, "relógio do grupo");
        Files.writeString(dir.resolve("players.properties"), p + "=sumiu\n");
        fails(dir, () -> Store.open(dir), "registro incoerente interrompe");

        Path live = tmp.resolve("world"), src = tmp.resolve("antigo");
        for (String f : List.of("dimensions/minecraft/overworld/region/r.0.0.mca", "players/data/u.dat", "players/stats/u.json", "imdd_dynamic.json")) {
            Files.createDirectories(src.resolve(f).getParent());
            Files.writeString(src.resolve(f), f);
        }
        Path dims = live.resolve("dimensions/saves/c"), data = dir.resolve("c");
        Files.createDirectories(dims.getParent());
        Importer.copy(src, live, dims, data);
        check(Files.exists(dims.resolve("overworld/region/r.0.0.mca")) && Files.exists(data.resolve("playerdata/u.dat"))
                && Files.exists(data.resolve("stats/u.json")) && Files.exists(data.resolve("imdd_dynamic.json")), "importação");
        check(Files.readString(src.resolve("players/data/u.dat")).equals("players/data/u.dat"), "origem intacta");
        fails(dims, () -> Importer.copy(src, live, dims, data), "não sobrescreve");
        fails(dims, () -> Importer.copy(live, live, live.resolve("dimensions/saves/d"), dir.resolve("d")), "não importa o mundo em uso");
        // unload, evict, lixeira
        Store t = Store.open(tmp.resolve("t/saves_groups"));
        UUID q = UUID.randomUUID();
        t.putGroup(new Store.Group("x", 1L, "minecraft:normal", null));
        t.assign(q, "x");
        Path xDims = tmp.resolve("t/dimensions/saves/x");
        Files.createDirectories(xDims);
        Files.writeString(xDims.resolve("r"), "mundo");
        fails(xDims, () -> t.trash("x", xDims), "não apaga grupo carregado");
        fails(xDims, () -> t.trash(Groups.MAIN, tmp.resolve("t")), "não apaga o principal");
        t.setUnloaded("x", true);
        check(Store.open(t.directory()).isUnloaded("x") && Store.open(t.directory()).groupOfPlayer(q).equals(Groups.MAIN),
                "descarregado persiste e devolve ao principal");
        Properties rules = new Properties();
        rules.setProperty("keep_inventory", "true");
        t.saveSettings("x", "gamerules", rules);
        check(t.settings("x", "gamerules").equals(rules) && t.settings("y", "gamerules").isEmpty(), "ajustes por grupo");
        Path bin = t.trash("x", xDims);
        check(!t.exists("x") && !Files.exists(xDims) && Files.readString(bin.resolve("dimensoes/r")).equals("mundo")
                && Files.exists(bin.resolve("dados/gamerules.properties")), "vai para a lixeira, sem apagar");
        check(!Store.open(t.directory()).exists("x"), "remoção persiste");

        // estado em memória esquecido
        Scopes.forget("b");
        Scopes.run("b", () -> check(Fake.MAP.isEmpty() && Fake.cfg.value == 1, "grupo esquecido volta do zero"));
        check(Fake.cfg.value == 9, "esquecer b não afeta o principal");

        // clima
        Random r = new Random(1);
        WeatherCycle a = new WeatherCycle(r), b = new WeatherCycle(r);
        a.set(WeatherCycle.Sky.THUNDER, 500, r);
        for (int i = 0; i < 120; i++) { a.tick(true, r); b.tick(true, r); }
        check(a.rain() == 1f && a.thunder() == 1f && b.rain() == 0f && b.sky() == WeatherCycle.Sky.CLEAR, "climas independentes");
        for (int i = 0; i < 1000; i++) a.tick(false, r);
        check(a.sky() == WeatherCycle.Sky.THUNDER && a.ticksLeft() == 380, "gamerule congela o clima");
        for (int i = 0; i < 380; i++) a.tick(true, r);
        check(a.sky() == WeatherCycle.Sky.CLEAR, "clima termina");
        Properties w = new Properties();
        a.write(w);
        WeatherCycle c = new WeatherCycle(r);
        c.read(w);
        check(c.sky() == a.sky() && c.ticksLeft() == a.ticksLeft(), "clima persiste");

        // executores especiais (pacote de teste no lugar do vanilla)
        Runnable plain = () -> {};
        check(!br.com.irmandade.saves.core.Executors.isSpecial(plain, "br.com.irmandade.saves."), "lambda comum é embrulhado");
        check(br.com.irmandade.saves.core.Executors.isSpecial(new Special(), "br.com.irmandade.saves."), "executor especial é preservado");
        System.out.println("OK: " + checks + " verificações");
    }
}
