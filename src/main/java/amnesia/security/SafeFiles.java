package amnesia.security;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * File-name and path checks for anything that comes from a request (upload names, file names
 * sent back by the pages, hierarchy names, names returned by Zenodo/Dataverse).
 *
 * <p>Names are kept as close to the original as possible, because the pages upload a file and
 * then refer to it again by {@code file.name}; both calls must end up with the same name.</p>
 */
public final class SafeFiles {

    private SafeFiles() {
    }

    /**
     * Reduces a client-supplied name to a plain file name: drops any folder part (both / and \),
     * removes control characters and characters Windows does not allow, and rejects names that
     * would point to a folder ("", ".", "..").
     *
     * @throws IllegalArgumentException if nothing usable is left
     */
    public static String fileName(String original) {
        if (original == null) {
            throw new IllegalArgumentException("Missing file name");
        }
        String name = original.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        StringBuilder clean = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 0x20 || c == 0x7f || "<>:\"|?*".indexOf(c) >= 0) {
                continue;
            }
            clean.append(c);
        }
        // Windows ignores trailing dots and spaces, which could turn "x.." into "x".
        String result = clean.toString().strip();
        while (result.endsWith(".")) {
            result = result.substring(0, result.length() - 1).strip();
        }
        if (result.isEmpty() || result.equals(".") || result.equals("..")) {
            throw new IllegalArgumentException("Invalid file name: " + original);
        }
        // Device names (CON, NUL, COM1, ...) cannot be used as file names on Windows.
        String stem = result.contains(".") ? result.substring(0, result.indexOf('.')) : result;
        if (stem.strip().toUpperCase().matches("CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9]")) {
            result = "_" + result;
        }
        return result;
    }

    /** Resolves a client-supplied file name inside {@code dir}; the result is always a direct child of dir. */
    public static File resolve(String dir, String name) {
        return resolve(new File(dir), name);
    }

    /** Resolves a client-supplied file name inside {@code dir}; the result is always a direct child of dir. */
    public static File resolve(File dir, String name) {
        Path base = dir.toPath().toAbsolutePath().normalize();
        Path target = base.resolve(fileName(name)).normalize();
        if (!base.equals(target.getParent())) {
            throw new IllegalArgumentException("Invalid file name: " + name);
        }
        return target.toFile();
    }

    /** True if {@code path} is inside {@code root} (and is not root itself). */
    public static boolean isStrictlyInside(Path path, Path root) {
        Path p = path.toAbsolutePath().normalize();
        Path r = root.toAbsolutePath().normalize();
        return !p.equals(r) && p.startsWith(r);
    }

    /** True if {@code path} is {@code root} or inside it. */
    public static boolean isInsideOrEqual(String path, String root) {
        Path p = Paths.get(path).toAbsolutePath().normalize();
        Path r = Paths.get(root).toAbsolutePath().normalize();
        return p.startsWith(r);
    }
}
