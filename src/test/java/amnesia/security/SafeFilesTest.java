package amnesia.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SafeFilesTest {

    @TempDir
    Path dir;

    @Test
    void normalNamesAreKeptAsTheyAre() {
        assertEquals("patients.csv", SafeFiles.fileName("patients.csv"));
        assertEquals("my data (v2).csv", SafeFiles.fileName("my data (v2).csv"));
        assertEquals("ασθενείς.csv", SafeFiles.fileName("ασθενείς.csv"));
    }

    @Test
    void folderPartsAreDropped() {
        assertEquals("passwd", SafeFiles.fileName("../../etc/passwd"));
        assertEquals("win.ini", SafeFiles.fileName("C:\\Windows\\win.ini"));
        assertEquals("img1.dcm", SafeFiles.fileName("scan/series1/img1.dcm"));
    }

    @Test
    void namesThatPointToFoldersAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> SafeFiles.fileName(".."));
        assertThrows(IllegalArgumentException.class, () -> SafeFiles.fileName("a/.."));
        assertThrows(IllegalArgumentException.class, () -> SafeFiles.fileName("folder/"));
        assertThrows(IllegalArgumentException.class, () -> SafeFiles.fileName(""));
        assertThrows(IllegalArgumentException.class, () -> SafeFiles.fileName(null));
        assertThrows(IllegalArgumentException.class, () -> SafeFiles.fileName("..."));
    }

    @Test
    void windowsSpecialNamesAndCharactersAreNeutralised() {
        assertEquals("_CON.csv", SafeFiles.fileName("CON.csv"));
        assertEquals("_nul", SafeFiles.fileName("nul"));
        assertEquals("ab.csv", SafeFiles.fileName("a\u0000b.csv"));
        // NTFS alternate data streams ("name::$DATA") need a colon; colons are removed.
        assertEquals("file.txt$DATA", SafeFiles.fileName("file.txt::$DATA"));
        assertEquals("xy.csv", SafeFiles.fileName("x:y?.csv"));
    }

    @Test
    void resolvedFilesStayInsideTheFolder() {
        File f = SafeFiles.resolve(dir.toFile(), "../../outside.txt");
        assertEquals(dir.toAbsolutePath().normalize(), f.toPath().getParent());
        assertEquals("outside.txt", f.getName());
    }

    @Test
    void insideChecks() {
        Path root = dir.resolve("amnesiaResults");
        assertTrue(SafeFiles.isStrictlyInside(root.resolve("ABC123"), root));
        assertFalse(SafeFiles.isStrictlyInside(root, root));
        assertFalse(SafeFiles.isStrictlyInside(root.resolve(".."), root));
        assertFalse(SafeFiles.isStrictlyInside(dir.resolve("amnesiaResultsX"), root));
        assertTrue(SafeFiles.isInsideOrEqual(root.toString(), root.toString()));
        assertFalse(SafeFiles.isInsideOrEqual(dir.resolve("Documents").toString(), root.toString()));
    }
}
