package br.com.irmandade.saves.core;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.*;
import java.util.List;
import java.util.stream.Stream;

/** Copia um save 26.x (mundo parado) para um grupo novo. A origem nunca é alterada. */
public final class Importer {
    private static final List<String> ROLES = List.of("overworld", "the_nether", "the_end");
    private static final List<String> ECLIPSE_FILES = List.of("imdd_dynamic.json", "ecs_temporadas.json");

    private Importer() {}

    /**
     * @param dimensions pasta &lt;mundo&gt;/dimensions/saves/&lt;grupo&gt; (não pode existir)
     * @param data       pasta &lt;mundo&gt;/saves_groups/&lt;grupo&gt; (não pode existir)
     * O grupo só passa a existir quando o chamador o grava no Store, depois deste método.
     */
    public static void copy(Path source, Path liveWorld, Path dimensions, Path data) throws IOException {
        Path src = source.toRealPath(), live = liveWorld.toRealPath();
        if (src.startsWith(live) || live.startsWith(src)) throw new IOException("a origem não pode conter nem estar dentro do mundo em uso");
        if (!Files.isDirectory(src.resolve("dimensions/minecraft/overworld")))
            throw new IOException("não é um save 26.x (abra-o uma vez na 26.4 para converter): " + src);
        if (Files.exists(dimensions) || Files.exists(data))
            throw new IOException("sobras de uma tentativa anterior; confira e apague: " + dimensions + " e " + data);
        requireUnlocked(src);

        Path stageDim = dimensions.resolveSibling("." + dimensions.getFileName() + ".importando");
        Path stageData = data.resolveSibling("." + data.getFileName() + ".importando");
        delete(stageDim);
        delete(stageData);
        try {
            Files.createDirectories(stageDim);
            Files.createDirectories(stageData);
            for (String role : ROLES) copyTree(src.resolve("dimensions/minecraft").resolve(role), stageDim.resolve(role));
            copyTree(src.resolve("players/data"), stageData.resolve("playerdata"));
            copyTree(src.resolve("players/stats"), stageData.resolve("stats"));
            copyTree(src.resolve("players/advancements"), stageData.resolve("advancements"));
            for (String f : ECLIPSE_FILES) if (Files.isRegularFile(src.resolve(f))) Files.copy(src.resolve(f), stageData.resolve(f));
            Files.move(stageDim, dimensions, StandardCopyOption.ATOMIC_MOVE);
            Files.move(stageData, data, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            delete(stageDim);
            delete(stageData);
        }
    }

    private static void requireUnlocked(Path world) throws IOException {
        Path lock = world.resolve("session.lock");
        if (!Files.exists(lock)) return;
        try (FileChannel c = FileChannel.open(lock, StandardOpenOption.WRITE); FileLock l = c.tryLock()) {
            if (l == null) throw new IOException("o mundo de origem está aberto em outro processo");
        } catch (OverlappingFileLockException e) {
            throw new IOException("o mundo de origem está aberto neste servidor");
        }
    }

    private static void copyTree(Path from, Path to) throws IOException {
        if (!Files.isDirectory(from)) return;
        try (Stream<Path> walk = Files.walk(from)) {
            for (Path p : walk.toList()) {
                if (Files.isSymbolicLink(p)) throw new IOException("links simbólicos não são importados: " + p);
                Path dest = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(dest); else Files.copy(p, dest);
            }
        }
    }

    private static void delete(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }
}
