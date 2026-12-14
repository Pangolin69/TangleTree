package fi.helsinki.tangletree;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Keeps a copy of the open project in the user's TangleTree folder while the program runs, and
 * finds copies left behind by a session that did not close normally. Each running window owns a
 * lock file named after its process; a lock whose process is gone marks a crash.
 */
final class Autosave {
    private Autosave() {}

    static Path dir() {
        String custom = System.getProperty("tangletree.home");
        return custom != null ? Path.of(custom) : Path.of(System.getProperty("user.home"), ".tangletree");
    }

    static long pid() {
        return ProcessHandle.current().pid();
    }

    static Path file(long pid) {
        return dir().resolve("autosave-" + pid + ".tangle");
    }

    static Path lock(long pid) {
        return dir().resolve("running-" + pid + ".lock");
    }

    /** Marks this session as running. */
    static void start() {
        try {
            Files.createDirectories(dir());
            Files.writeString(lock(pid()), String.valueOf(System.currentTimeMillis()));
            Runtime.getRuntime().addShutdownHook(new Thread(Autosave::clean)); // a normal exit leaves nothing to recover
        } catch (IOException ignored) {
            // no autosave folder: recovery is simply unavailable
        }
    }

    /** Saves a copy of the project; the original project file, if any, is noted in it. */
    static void save(Settings s, Path project) throws IOException {
        Files.createDirectories(dir());
        Properties p = s.toProperties(null);
        if (project != null) p.setProperty("autosave.project", project.toAbsolutePath().toString());
        p.setProperty("autosave.time", String.valueOf(System.currentTimeMillis()));
        Path tmp = dir().resolve("autosave-" + pid() + ".tmp");
        Settings.storeSorted(p, tmp);
        Files.move(tmp, file(pid()), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
    }

    /** Removes this session's lock and copy (normal exit). */
    static void clean() {
        try {
            Files.deleteIfExists(file(pid()));
            Files.deleteIfExists(lock(pid()));
        } catch (IOException ignored) {
            // nothing to clean
        }
    }

    /** Copies left by sessions whose process no longer runs, newest first. */
    static List<Path> orphans() {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(dir())) return out;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir(), "running-*.lock")) {
            for (Path l : ds) {
                String n = l.getFileName().toString();
                long pid;
                try {
                    pid = Long.parseLong(n.substring(8, n.length() - 5));
                } catch (NumberFormatException e) {
                    continue;
                }
                if (pid == pid() || ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) continue;
                if (Files.exists(file(pid))) out.add(file(pid));
                else Files.deleteIfExists(l);
            }
        } catch (IOException ignored) {
            // unreadable folder: nothing to recover
        }
        out.sort((a, b) -> Long.compare(time(b), time(a)));
        return out;
    }

    static long time(Path f) {
        try {
            return f.toFile().lastModified();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** Deletes a recovered copy and its lock. */
    static void discard(Path autosave) {
        try {
            String n = autosave.getFileName().toString();
            String pid = n.substring(9, n.length() - 7);
            Files.deleteIfExists(autosave);
            Files.deleteIfExists(dir().resolve("running-" + pid + ".lock"));
        } catch (IOException | RuntimeException ignored) {
            // already gone
        }
    }
}
