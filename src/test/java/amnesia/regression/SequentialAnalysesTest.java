package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

/**
 * Amnesia is used for one analysis after another without restarting. A second analysis must give
 * exactly the same results as the first one (the string dictionary used to carry over between
 * analyses, making e.g. the anonymization rules fail with HTTP 500 the second time).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "amnesia.security.token=" + SequentialAnalysesTest.TOKEN,
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-sequential-tests"
})
class SequentialAnalysesTest {

    static final String TOKEN = "sequential-test-token-0000000001";

    @Autowired
    Environment env;

    private ScenarioRunner runner() {
        String base = "http://127.0.0.1:" + env.getProperty("local.server.port") + "/";
        return new ScenarioRunner(base, TOKEN, List.of());
    }

    /** Same window: load the data again and run a second analysis. */
    @Test
    void secondAnalysisInTheSameWindow() {
        Scenario first = Scenarios.restPipeline();
        Scenario twice = new Scenario("rest_pipeline_twice");
        twice.steps.addAll(first.steps);
        twice.steps.addAll(Scenarios.restPipeline().steps);
        String transcript = runner().run(twice);

        int half = transcript.indexOf("\n### loadData", transcript.indexOf("### loadData") + 1);
        String firstRun = transcript.substring(transcript.indexOf("### loadData"), half).strip();
        String secondRun = transcript.substring(half).strip();
        assertEquals(firstRun, secondRun);
    }

    /** A new session (e.g. after the previous one expired) in the same running Amnesia. */
    @Test
    void analysisInANewSessionAfterAnotherOne() {
        ScenarioRunner r = runner();
        String first = r.run(Scenarios.restPipeline());
        String second = r.run(Scenarios.restPipeline());
        assertEquals(first, second);
    }
}
