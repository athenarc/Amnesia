package amnesia.regression;

import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

/**
 * Runs every scenario against the application started on a random port (desktop edition, with
 * the local-only lock-down active) and compares the transcript with the golden one recorded from
 * the previous release. Any difference in results, JSON shape or status codes fails the build.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "amnesia.security.token=" + RegressionTest.TOKEN,
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-regression-tests"
})
class RegressionTest {

    static final String TOKEN = "regression-test-token-0000000001";

    @Autowired
    Environment env;

    @TestFactory
    Stream<DynamicTest> scenariosMatchPreviousRelease() {
        String base = "http://127.0.0.1:" + env.getProperty("local.server.port") + "/";
        String root = Paths.get(env.getProperty("amnesia.storage.desktop-root"), "amnesiaResults")
                .toAbsolutePath().toString();
        ScenarioRunner runner = new ScenarioRunner(base, TOKEN, List.of(root));

        return Scenarios.all().stream().map(s -> DynamicTest.dynamicTest(s.name, () -> {
            String expected = golden(s.name);
            String actual = runner.run(s);
            if (!expected.equals(actual)) {
                Path out = Paths.get("target", "regression-actual", s.name + ".txt");
                Files.createDirectories(out.getParent());
                Files.writeString(out, actual, StandardCharsets.UTF_8);
                fail("Scenario " + s.name + " differs from the previous release. " + firstDifference(expected, actual)
                        + "\nFull output: " + out.toAbsolutePath());
            }
        }));
    }

    private static String golden(String name) throws IOException {
        try (InputStream in = RegressionTest.class.getClassLoader()
                .getResourceAsStream("regression/golden/" + name + ".txt")) {
            if (in == null) {
                throw new IOException("Missing golden file for " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }

    private static String firstDifference(String expected, String actual) {
        String[] e = expected.split("\n", -1);
        String[] a = actual.split("\n", -1);
        String step = "?";
        for (int i = 0; i < Math.max(e.length, a.length); i++) {
            String el = i < e.length ? e[i] : "<end>";
            String al = i < a.length ? a[i] : "<end>";
            if (el.startsWith("### ")) {
                step = el;
            }
            if (!el.equals(al)) {
                return "First difference at line " + (i + 1) + " (" + step + "):\n  expected: " + cut(el)
                        + "\n  actual:   " + cut(al);
            }
        }
        return "";
    }

    private static String cut(String s) {
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }
}
