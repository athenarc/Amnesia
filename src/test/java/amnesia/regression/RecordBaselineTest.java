package amnesia.regression;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Records the golden transcripts from a running reference installation. Skipped in normal builds.
 *
 * <pre>
 * mvn test -Dtest=RecordBaselineTest -Damnesia.baseline.url=http://localhost:8080/amnesia/ \
 *          -Damnesia.baseline.root=C:\Users\me\amnesiaResults
 * </pre>
 *
 * The reference used for the committed files: release before the Spring Boot migration
 * (commit c844718, Spring 4 WAR on Tomcat 9, edition "windows").
 */
@EnabledIfSystemProperty(named = "amnesia.baseline.url", matches = ".+")
class RecordBaselineTest {

    @Test
    void record() throws Exception {
        String url = System.getProperty("amnesia.baseline.url");
        String root = System.getProperty("amnesia.baseline.root", "");
        String outDir = System.getProperty("amnesia.golden.dir", "src/test/resources/regression/golden");
        ScenarioRunner runner = new ScenarioRunner(url, "unused", root.isEmpty() ? List.of() : List.of(root));
        Path dir = Paths.get(outDir);
        Files.createDirectories(dir);
        for (Scenario s : Scenarios.all()) {
            Files.writeString(dir.resolve(s.name + ".txt"), runner.run(s), StandardCharsets.UTF_8);
        }
    }
}
