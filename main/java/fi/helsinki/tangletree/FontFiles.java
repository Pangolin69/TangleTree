package fi.helsinki.tangletree;

import java.awt.Font;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Finds the TrueType file behind a font family and style, so PDFs can embed it. */
final class FontFiles {
    private FontFiles() {}

    record Face(File file, Font font) {}

    private static final Map<String, Face> CACHE = new HashMap<>();
    private static List<File> files;

    static synchronized Face find(String family, int style) {
        String key = family.toLowerCase(Locale.ROOT) + "|" + style;
        if (CACHE.containsKey(key)) return CACHE.get(key);
        Face found = null;
        String fam = family.toLowerCase(Locale.ROOT);
        String squashed = fam.replace(" ", "");
        List<File> candidates = new ArrayList<>(), rest = new ArrayList<>();
        for (File f : files()) {
            String n = f.getName().toLowerCase(Locale.ROOT).replace(" ", "").replace("-", "").replace("_", "");
            String stem = squashed.length() > 5 ? squashed.substring(0, 5) : squashed;
            (n.contains(stem) ? candidates : rest).add(f);
        }
        found = search(candidates, fam, style);
        if (found == null && candidates.isEmpty()) found = search(rest, fam, style);
        CACHE.put(key, found);
        return found;
    }

    private static Face search(List<File> list, String fam, int style) {
        for (File f : list) {
            try {
                if (!isTrueType(f)) continue;
                Font font = Font.createFont(Font.TRUETYPE_FONT, f);
                if (!font.getFamily(Locale.ENGLISH).toLowerCase(Locale.ROOT).equals(fam)) continue;
                String name = font.getFontName(Locale.ENGLISH).toLowerCase(Locale.ROOT);
                boolean bold = name.contains("bold") || name.contains("black") || name.contains("heavy");
                boolean italic = name.contains("italic") || name.contains("oblique");
                if (bold == ((style & Font.BOLD) != 0) && italic == ((style & Font.ITALIC) != 0)) return new Face(f, font);
            } catch (Exception ignored) {
                // unreadable font file
            }
        }
        return null;
    }

    /** TrueType outlines (glyf), not CFF/OpenType or collections. */
    static boolean isTrueType(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        if (!n.endsWith(".ttf")) return false;
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            int tag = r.readInt();
            return tag == 0x00010000 || tag == 0x74727565; // 1.0 or 'true'
        } catch (IOException e) {
            return false;
        }
    }

    private static List<File> files() {
        if (files != null) return files;
        files = new ArrayList<>();
        String home = System.getProperty("user.home", "");
        List<String> dirs = new ArrayList<>(List.of("/usr/share/fonts", "/usr/local/share/fonts", home + "/.fonts", home + "/.local/share/fonts",
                "/Library/Fonts", "/System/Library/Fonts", "/System/Library/Fonts/Supplemental", home + "/Library/Fonts"));
        String win = System.getenv("WINDIR");
        if (win != null) dirs.add(win + "\\Fonts");
        String local = System.getenv("LOCALAPPDATA");
        if (local != null) dirs.add(local + "\\Microsoft\\Windows\\Fonts");
        for (String d : dirs) {
            File dir = new File(d);
            if (!dir.isDirectory()) continue;
            try (var st = Files.walk(dir.toPath(), 4)) {
                st.filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".ttf")).forEach(p -> files.add(p.toFile()));
            } catch (IOException ignored) {
                // skip unreadable folders
            }
        }
        return files;
    }
}
