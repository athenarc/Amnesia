package data;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Whether a file is text in UTF-8, the only encoding that Amnesia reads.
 *
 * <p>A file in another encoding was read as UTF-8 all the same. A CSV that Excel saves on a Greek Windows as "CSV
 * (Comma delimited)" is in windows-1253: every Greek letter became the replacement character, which the readers then
 * removed, so the columns had empty names and showed the values of one another, with no message. "Unicode Text" of
 * Excel (UTF-16) failed with a message about a type. Such files are now refused, with what to do.</p>
 */
public final class TextEncoding {

    private static final String SAVE_AGAIN = " Save it again as UTF-8: in Excel, choose \"CSV UTF-8 (Comma delimited)\" in Save As.";

    /** What the user is told about a file in an encoding of Windows, or one that is not text. */
    public static final String NOT_UTF8 = "The file is not saved as UTF-8, so Amnesia cannot read its letters." + SAVE_AGAIN;

    /** What the user is told about a file with the mark of UTF-16 or UTF-32 at its start. */
    public static final String UTF16 = "The file is saved as UTF-16 (\"Unicode text\"), which Amnesia cannot read." + SAVE_AGAIN;

    private TextEncoding() {
    }

    /** Why the file cannot be read, or null: it is UTF-8 (plain ASCII too), with or without the mark of UTF-8. */
    public static String problemOf(File file) throws IOException {
        try (InputStream in = new BufferedInputStream(new FileInputStream(file), 1 << 16)) {
            return problemOf(in);
        }
    }

    /** As {@link #problemOf(File)}; reads the stream to its end, or to the first byte that is not UTF-8. */
    public static String problemOf(InputStream in) throws IOException {
        byte[] buffer = new byte[1 << 16];
        boolean start = true;
        int need = 0;        // bytes that the letter being read still needs
        int low = 0x80;      // what its next byte may be: this excludes the forms that UTF-8 does not allow
        int high = 0xBF;
        for (int length; (length = in.readNBytes(buffer, 0, buffer.length)) > 0; ) {
            if (start) {
                start = false;
                if (hasMarkOfUtf16(buffer, length)) {
                    return UTF16;
                }
            }
            for (int i = 0; i < length; i++) {
                int b = buffer[i] & 0xFF;
                if (need > 0) {
                    if (b < low || b > high) {
                        return NOT_UTF8;
                    }
                    need--;
                    low = 0x80;
                    high = 0xBF;
                } else if (b >= 0x80) {
                    low = 0x80;
                    high = 0xBF;
                    if (b >= 0xC2 && b <= 0xDF) {
                        need = 1;
                    } else if (b >= 0xE0 && b <= 0xEF) {
                        need = 2;
                        low = b == 0xE0 ? 0xA0 : 0x80;   // not a longer form of a short letter
                        high = b == 0xED ? 0x9F : 0xBF;  // not half of a pair of UTF-16
                    } else if (b >= 0xF0 && b <= 0xF4) {
                        need = 3;
                        low = b == 0xF0 ? 0x90 : 0x80;
                        high = b == 0xF4 ? 0x8F : 0xBF;  // not after the last character of Unicode
                    } else {
                        return NOT_UTF8;
                    }
                } else if (b == 0) {
                    return NOT_UTF8; // not text: UTF-16 without its mark has a zero in every Latin letter
                }
            }
        }
        return need > 0 ? NOT_UTF8 : null; // the file ends in the middle of a letter
    }

    private static boolean hasMarkOfUtf16(byte[] b, int length) {
        if (length < 2) {
            return false;
        }
        int first = b[0] & 0xFF;
        int second = b[1] & 0xFF;
        boolean utf32 = length >= 4 && first == 0 && second == 0 && (b[2] & 0xFF) == 0xFE && (b[3] & 0xFF) == 0xFF;
        return (first == 0xFF && second == 0xFE) || (first == 0xFE && second == 0xFF) || utf32;
    }
}
