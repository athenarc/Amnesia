package amnesia.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/** The pages show the version that is written in pom.xml (see docs/releasing.md). */
class VersionTest {

    @Test
    void thePagesShowTheVersionOfThePom() throws Exception {
        Matcher m = Pattern.compile("<artifactId>amnesia</artifactId>\\s*<version>([^<]+)</version>")
                .matcher(Files.readString(Path.of("pom.xml")));
        assertEquals(true, m.find(), "version in pom.xml");
        try (InputStream in = getClass().getResourceAsStream("/static/version_title.html")) {
            String page = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertEquals("<h4>Version " + m.group(1) + "</h4>", page.trim());
        }
    }
}
