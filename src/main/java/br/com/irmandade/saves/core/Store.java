package br.com.irmandade.saves.core;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Registro de grupos e de qual grupo cada jogador está. Gravação atômica (tmp + fsync + rename):
 * a troca de grupo tem um único ponto de confirmação e nunca copia itens.
 * Arquivo ilegível interrompe o servidor em vez de assumir "vazio".
 */
public final class Store {
    public record Group(String id, long seed, String preset, int[] spawn) {}

    private final Path dir;
    private final Map<String, Group> groups = new LinkedHashMap<>();
    private final Map<UUID, String> players = new HashMap<>();
    private final Set<String> unloaded = new TreeSet<>();

    private Store(Path dir) { this.dir = dir; }

    public static Store open(Path dir) throws IOException {
        Store s = new Store(dir);
        Properties g = read(dir.resolve("groups.properties"));
        for (String id : new TreeSet<>(g.stringPropertyNames())) {
            if (!Groups.isValidNewId(id)) throw new IOException("grupo inválido em groups.properties: " + id);
            String[] v = g.getProperty(id).split(";", -1);
            int[] spawn = v[2].isEmpty() ? null : Arrays.stream(v[2].split(",")).mapToInt(Integer::parseInt).toArray();
            s.groups.put(id, new Group(id, Long.parseLong(v[0]), v[1], spawn));
        }
        Properties p = read(dir.resolve("players.properties"));
        for (String uuid : p.stringPropertyNames()) {
            String group = p.getProperty(uuid);
            if (!s.exists(group)) throw new IOException("jogador " + uuid + " está num grupo inexistente: " + group);
            s.players.put(UUID.fromString(uuid), group);
        }
        for (String id : read(dir.resolve("unloaded.properties")).stringPropertyNames()) {
            if (!s.groups.containsKey(id)) continue;
            s.unloaded.add(id);
            s.evict(id);   // ninguém pode apontar para um grupo descarregado
        }
        return s;
    }

    public Path directory() { return dir; }
    public Path groupDir(String id) { return dir.resolve(id); }
    public boolean exists(String id) { return Groups.MAIN.equals(id) || groups.containsKey(id); }
    public Group group(String id) { return groups.get(id); }
    public Collection<Group> groups() { return List.copyOf(groups.values()); }
    public String groupOfPlayer(UUID id) { return players.getOrDefault(id, Groups.MAIN); }

    public void putGroup(Group g) throws IOException {
        if (!Groups.isValidNewId(g.id())) throw new IOException("id inválido: " + g.id());
        if (g.preset().contains(";")) throw new IOException("preset inválido");
        Group old = groups.put(g.id(), g);
        try { writeGroups(); } catch (IOException e) {
            if (old == null) groups.remove(g.id()); else groups.put(g.id(), old);
            throw e;
        }
    }

    public void assign(UUID player, String group) throws IOException {
        if (!exists(group)) throw new IOException("grupo inexistente: " + group);
        String old = players.put(player, group);
        try {
            writePlayers();
        } catch (IOException e) {
            if (old == null) players.remove(player); else players.put(player, old);
            throw e;
        }
    }

    private void writePlayers() throws IOException {
        Properties p = new Properties();
        players.forEach((k, v) -> p.setProperty(k.toString(), v));
        write(dir.resolve("players.properties"), p);
    }

    /** Devolve ao principal todos os registrados no grupo. Os arquivos do grupo não são tocados. */
    public int evict(String group) throws IOException {
        List<UUID> ids = players.entrySet().stream().filter(e -> e.getValue().equals(group)).map(Map.Entry::getKey).toList();
        if (ids.isEmpty()) return 0;
        ids.forEach(id -> players.put(id, Groups.MAIN));
        try { writePlayers(); } catch (IOException e) { ids.forEach(id -> players.put(id, group)); throw e; }
        return ids.size();
    }

    public long assignedTo(String group) { return players.values().stream().filter(group::equals).count(); }

    public boolean isUnloaded(String group) { return unloaded.contains(group); }

    public void setUnloaded(String group, boolean value) throws IOException {
        if (!groups.containsKey(group)) throw new IOException("grupo inexistente: " + group);
        boolean changed = value ? unloaded.add(group) : unloaded.remove(group);
        if (!changed) return;
        Properties p = new Properties();
        unloaded.forEach(id -> p.setProperty(id, "true"));
        try { write(dir.resolve("unloaded.properties"), p); }
        catch (IOException e) { if (value) unloaded.remove(group); else unloaded.add(group); throw e; }
    }

    /**
     * Tira o grupo do registro e MOVE suas pastas para saves_groups/.lixeira (nada é apagado).
     * O registro sai primeiro: se cair no meio, sobram pastas órfãs, nunca um grupo sem arquivos.
     */
    public Path trash(String group, Path dimensions) throws IOException {
        if (!groups.containsKey(group) || !unloaded.contains(group)) throw new IOException("descarregue o grupo antes: " + group);
        evict(group);
        setUnloaded(group, false);
        Group old = groups.remove(group);
        try { writeGroups(); } catch (IOException e) { groups.put(group, old); setUnloaded(group, true); throw e; }
        Path bin = dir.resolve(".lixeira").resolve(group + "-" + System.currentTimeMillis());
        Files.createDirectories(bin);
        if (Files.exists(groupDir(group))) Files.move(groupDir(group), bin.resolve("dados"));
        if (Files.exists(dimensions)) Files.move(dimensions, bin.resolve("dimensoes"));
        return bin;
    }

    /** Arquivo de ajustes do grupo (gamerules, dificuldade, clima). Vazio se ainda não existir. */
    public Properties settings(String group, String name) throws IOException {
        return read(groupDir(group).resolve(name + ".properties"));
    }

    public void saveSettings(String group, String name, Properties p) throws IOException {
        write(groupDir(group).resolve(name + ".properties"), p);
    }

    /** Hora do dia (ticks) de cada relógio do grupo, "chave=ticks". */
    public Map<String, Long> clocks(String group) throws IOException {
        Map<String, Long> out = new HashMap<>();
        Properties p = read(groupDir(group).resolve("clocks.properties"));
        for (String k : p.stringPropertyNames()) out.put(k, Long.parseLong(p.getProperty(k)));
        return out;
    }

    public void saveClocks(String group, Map<String, Long> clocks) throws IOException {
        Properties p = new Properties();
        clocks.forEach((k, v) -> p.setProperty(k, Long.toString(v)));
        write(groupDir(group).resolve("clocks.properties"), p);
    }

    private void writeGroups() throws IOException {
        Properties p = new Properties();
        for (Group g : groups.values()) {
            String spawn = g.spawn() == null ? "" : g.spawn()[0] + "," + g.spawn()[1] + "," + g.spawn()[2];
            p.setProperty(g.id(), g.seed() + ";" + g.preset() + ";" + spawn);
        }
        write(dir.resolve("groups.properties"), p);
    }

    private static Properties read(Path f) throws IOException {
        Properties p = new Properties();
        if (Files.exists(f)) try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) { p.load(r); }
        return p;
    }

    private static void write(Path f, Properties p) throws IOException {
        Files.createDirectories(f.getParent());
        StringWriter w = new StringWriter();
        p.store(w, "gerado pelo mod saves; edite apenas com o servidor parado");
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        try (FileChannel c = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            ByteBuffer b = StandardCharsets.UTF_8.encode(w.toString());
            while (b.hasRemaining()) c.write(b);
            c.force(true);
        }
        Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
