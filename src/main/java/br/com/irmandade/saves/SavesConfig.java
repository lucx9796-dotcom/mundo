package br.com.irmandade.saves;

import net.fabricmc.loader.api.FabricLoader;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** config/saves.properties */
public final class SavesConfig {
    public static Set<String> isolated;
    /** true: exige admin (nível 3); false: basta mestre de jogo (nível 2). */
    public static boolean crossNeedsAdmin;

    private SavesConfig() {}

    static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("saves.properties");
        Properties p = new Properties();
        try {
            if (Files.exists(file)) {
                try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { p.load(r); }
            } else {
                Files.writeString(file, """
                        # comandos (além de tp/teleport) que nunca alcançam outro grupo
                        isolated=kill,damage,clear,item,loot,experience,enchant,advancement,recipe,spreadplayers,data,ride,rotate,attribute,spectate
                        # nível para give/effect atravessarem grupos: admin ou gamemaster
                        cross_group=admin
                        """);
                try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { p.load(r); }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        isolated = new HashSet<>(Arrays.asList(p.getProperty("isolated", "kill").trim().split("\\s*,\\s*")));
        isolated.add("kill");
        isolated.add("damage");   // também em arquivos antigos: dano letal equivale a /kill
        crossNeedsAdmin = !p.getProperty("cross_group", "admin").trim().equals("gamemaster");
    }
}
