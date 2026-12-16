package data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Files as Windows users have them. Excel on a Greek Windows saves "CSV (Comma delimited)" in windows-1253 and
 * "Unicode Text" in UTF-16; only "CSV UTF-8" is UTF-8 (with its mark at the start). Amnesia reads UTF-8 only.
 */
class TextEncodingTest {

    private static final String GREEK = "κωδικός;όνομα;ηλικία\r\n1;Μαρία;18\r\n2;Γιώργος;25\r\n";

    private static String problemOf(byte[] bytes) throws IOException {
        return TextEncoding.problemOf(new ByteArrayInputStream(bytes));
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            all.writeBytes(part);
        }
        return all.toByteArray();
    }

    @Test
    void utf8IsRead() throws IOException {
        assertNull(problemOf(GREEK.getBytes(StandardCharsets.UTF_8)));
        assertNull(problemOf("id,age\n1,20\n".getBytes(StandardCharsets.US_ASCII)), "plain ASCII is UTF-8 too");
        assertNull(problemOf(new byte[0]), "an empty file has nothing that cannot be read");
        assertNull(problemOf("a,b\n1,€ 😀 中文 ñ\n".getBytes(StandardCharsets.UTF_8)), "letters of 2, 3 and 4 bytes");
    }

    /** "CSV UTF-8" of Excel starts with the mark of UTF-8. */
    @Test
    void utf8WithItsMarkIsRead() throws IOException {
        assertNull(problemOf(join(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}, GREEK.getBytes(StandardCharsets.UTF_8))));
    }

    /** "CSV (Comma delimited)" of Excel on a Greek Windows, and the same on a western one. */
    @Test
    void theEncodingsOfWindowsAreRefused() throws IOException {
        assertEquals(TextEncoding.NOT_UTF8, problemOf(GREEK.getBytes(Charset.forName("windows-1253"))));
        assertEquals(TextEncoding.NOT_UTF8, problemOf(GREEK.getBytes(Charset.forName("ISO-8859-7"))));
        assertEquals(TextEncoding.NOT_UTF8, problemOf("name,city\nJosé,Málaga\n".getBytes(Charset.forName("windows-1252"))));
    }

    /** Only letters of ASCII: the same bytes in every encoding of Windows and in UTF-8. Nothing is lost, so it is read. */
    @Test
    void anAsciiFileOfWindowsIsRead() throws IOException {
        assertNull(problemOf("id;age;city\r\n1;20;Athens\r\n".getBytes(Charset.forName("windows-1253"))));
    }

    /** "Unicode Text" of Excel, with the mark of UTF-16; and UTF-16 and UTF-32 from other programs. */
    @Test
    void utf16IsRefused() throws IOException {
        byte[] littleEndian = join(new byte[] {(byte) 0xFF, (byte) 0xFE}, GREEK.getBytes(StandardCharsets.UTF_16LE));
        byte[] bigEndian = join(new byte[] {(byte) 0xFE, (byte) 0xFF}, GREEK.getBytes(StandardCharsets.UTF_16BE));
        assertEquals(TextEncoding.UTF16, problemOf(littleEndian));
        assertEquals(TextEncoding.UTF16, problemOf(bigEndian));
        assertEquals(TextEncoding.UTF16, problemOf(join(new byte[] {0, 0, (byte) 0xFE, (byte) 0xFF}, "id".getBytes(Charset.forName("UTF-32BE")))));
        // Without the mark: every Latin letter has a zero next to it, which no text in UTF-8 has.
        assertEquals(TextEncoding.NOT_UTF8, problemOf("id,age\n1,20\n".getBytes(StandardCharsets.UTF_16LE)));
        assertEquals(TextEncoding.NOT_UTF8, problemOf(GREEK.getBytes(StandardCharsets.UTF_16BE)));
    }

    /** Bytes that look like UTF-8 but are not allowed in it. */
    @Test
    void whatUtf8DoesNotAllowIsRefused() throws IOException {
        int[][] wrong = {
                {0xC0, 0xAF},             // "/" in two bytes
                {0xE0, 0x80, 0xAF},       // "/" in three bytes
                {0xED, 0xA0, 0x80},       // half of a pair of UTF-16
                {0xF4, 0x90, 0x80, 0x80}, // after the last character of Unicode
                {0xF8, 0x88, 0x80, 0x80, 0x80},
                {0x80},                   // a byte that only continues a letter
                {0xCE, 0x41},             // a letter that is not finished
        };
        for (int[] bytes : wrong) {
            byte[] text = new byte[bytes.length + 2]; // between two letters
            text[0] = 'a';
            for (int i = 0; i < bytes.length; i++) {
                text[i + 1] = (byte) bytes[i];
            }
            text[text.length - 1] = 'b';
            assertEquals(TextEncoding.NOT_UTF8, problemOf(text), java.util.Arrays.toString(bytes));
        }
        // The file ends in the middle of a letter, of two bytes and of three.
        assertEquals(TextEncoding.NOT_UTF8, problemOf(new byte[] {'a', (byte) 0xCE}));
        assertEquals(TextEncoding.NOT_UTF8, problemOf(new byte[] {'a', (byte) 0xE2, (byte) 0x82}));
    }

    /**
     * The file is read in pieces: a letter that is cut by the end of a piece is still one letter, and a wrong byte
     * after many good ones is still found.
     */
    @Test
    void aLargeFile(@TempDir Path folder) throws IOException {
        StringBuilder rows = new StringBuilder("α"); // one odd byte first: the Greek letters fall on every boundary
        while (rows.length() < 300_000) {
            rows.append("Θεσσαλονίκη,Ηράκλειο,€,😀\n");
        }
        byte[] good = join(new byte[] {'x'}, rows.toString().getBytes(StandardCharsets.UTF_8));
        File file = folder.resolve("large.csv").toFile();
        Files.write(file.toPath(), good);
        assertNull(TextEncoding.problemOf(file));

        byte[] bad = good.clone();
        bad[bad.length - 5] = (byte) 0xD3; // one letter of windows-1253 near the end
        bad[bad.length - 4] = ',';
        Files.write(file.toPath(), bad);
        assertEquals(TextEncoding.NOT_UTF8, TextEncoding.problemOf(file));
        assertEquals(true, file.delete(), "the file is closed after the check: it can be deleted on Windows");
    }

    /** A stream that gives a few bytes at a time, as a slow disk or a network folder does. */
    @Test
    void piecesOfAnySize() throws IOException {
        byte[] bytes = GREEK.repeat(50).getBytes(StandardCharsets.UTF_8);
        InputStream slow = new ByteArrayInputStream(bytes) {
            @Override
            public synchronized int read(byte[] b, int off, int len) {
                return super.read(b, off, Math.min(len, 3));
            }
        };
        assertNull(TextEncoding.problemOf(slow));
    }
}
