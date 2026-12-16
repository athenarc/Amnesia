package controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The header that names a saved file (found testing 2.1.0-rc.2 on Windows). The name of the dataset was written in it
 * as it is: a Greek name sent no header at all (the file was saved as "saveanonymizedataset", without an extension),
 * an accent was read in the code page of Windows, and a comma or a semicolon made a header that the window refuses.
 */
class AttachmentNameTest {

    /** The name that a browser takes from the header: the encoded one. */
    private static String encodedName(String header) {
        String mark = "filename*=UTF-8''";
        return URLDecoder.decode(header.substring(header.indexOf(mark) + mark.length()).replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    private static String asciiName(String header) {
        int start = header.indexOf("filename=\"") + "filename=\"".length();
        return header.substring(start, header.indexOf('"', start));
    }

    @Test
    void aPlainName() {
        String header = AppCon.attachment("anonymized_data.csv");
        assertEquals("attachment; filename=\"anonymized_data.csv\"; filename*=UTF-8''anonymized_data.csv", header);
    }

    @ParameterizedTest
    @ValueSource(strings = {"anonymized_ασθενείς.csv", "anonymized_ασθενείς 2026.csv", "anonymized_été.csv", "anonymized_données 数据.csv",
        "anonymized_a,b;c.csv", "anonymized_o'neil (1).csv", "anonymized_my data.csv", "anonymized_100% final.csv",
        "anonymized_\"quoted\".csv", "anonymized_a+b=c&d.csv", "anonymized_😀.csv", "range_hier_ηλικία.json", "anonymized_rules_πόλη.txt"})
    void theNameIsSentWhole(String name) {
        String header = AppCon.attachment(name);
        assertEquals(name, encodedName(header), header);
        // The header itself: only characters that every server and browser accepts, and one value.
        assertTrue(header.chars().allMatch(c -> c >= 0x20 && c < 0x7F), header);
        String encoded = header.substring(header.indexOf("filename*="));
        assertFalse(encoded.contains(",") || encoded.contains(";") || encoded.contains(" ") || encoded.contains("\""), header);
        // The plain form, for programs that do not read the encoded one: the same length, with "_" for what it cannot have.
        String ascii = asciiName(header);
        assertEquals(name.length(), ascii.length(), header);
        assertFalse(ascii.matches(".*[\"\\\\%,;].*"), "nothing that ends the name or the header: " + header);
        assertTrue(ascii.endsWith(name.substring(name.lastIndexOf('.'))), "the extension stays: " + header);
        assertEquals("attachment; filename=\"" + ascii + "\"; " + encoded, header);
    }
}
