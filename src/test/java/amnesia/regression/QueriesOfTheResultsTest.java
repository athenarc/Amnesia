package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The queries of the results were never finished: they failed for a column with a hierarchy of values,
 * for an empty or not numeric limit and for a range at level 0 (HTTP 500), and otherwise counted wrong. No page offers
 * them any more, their dialogs, scripts and classes are deleted, and the call is refused with a reason, whatever it is
 * asked.
 */
@SpringBootTest(properties = {
        "amnesia.security.token=queries-of-the-results-token-0001",
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-queries-of-the-results-tests"
})
class QueriesOfTheResultsTest {

    private static final String NOT_AVAILABLE = "The queries of the results are not available in this version.";

    @Autowired
    WebApplicationContext context;

    private MockMvc mvc;
    private MockHttpSession session;

    @BeforeEach
    void start() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        session = new MockHttpSession(null, java.util.UUID.randomUUID().toString()); // the name of its folder
    }

    @AfterEach
    void stop() {
        org.springframework.util.FileSystemUtils.deleteRecursively(Path.of(controller.AppCon.storageRoot, session.getId()).toFile());
    }

    @Test
    void withoutADataset() throws Exception {
        refused(call(post("/action/getresultsstatisticsqueries")));
    }

    @Test
    void withBothDatasets() throws Exception {
        load();
        run();
        ok(call(post("/action/setselectednode").param("selectednode", "3")));
        ok(call(post("/action/getanondataset").param("start", "0").param("length", "10"))); // what the Results page does
        // A range of the column: before, numbers that were not checked.
        refused(call(query("20", "40")));
        // An empty limit: HTTP 500 before.
        refused(call(query("", "40")));
    }

    /** The classes of the queries are not in the application: nothing can count with them by mistake. */
    @Test
    void theirClassesAreDeleted() {
        for (String name : new String[] {"statistics.Queries", "statistics.Results", "statistics.ResultsToJson"}) {
            assertThrows(ClassNotFoundException.class, () -> Class.forName(name), name);
        }
        // What the pages and the transcripts of the regression tests still use of the package stays.
        for (String name : new String[] {"statistics.ColumnsNamesAndTypes", "statistics.HierarchiesAndLevels"}) {
            assertDoesNotThrow(() -> Class.forName(name), name);
        }
    }

    /** The pages and their scripts, as they are in the jar, have nothing of the queries: no dialog, no call. */
    @Test
    void thePagesHaveNothingOfTheQueries() throws Exception {
        PathMatchingResourcePatternResolver files = new PathMatchingResourcePatternResolver();
        List<Resource> own = Stream.of("classpath:/static/*.html", "classpath:/static/js/**/*.js")
                .flatMap(pattern -> {
                    try {
                        return Stream.of(files.getResources(pattern));
                    } catch (java.io.IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                })
                .filter(file -> !file.getFilename().contains(".min.")) // not the libraries
                .collect(Collectors.toList());
        List<String> names = own.stream().map(Resource::getFilename).collect(Collectors.toList());
        assertTrue(names.containsAll(List.of("myresults.html", "myanonymizeddataset.html", "uploadfile.js")), names.toString());
        for (Resource file : own) {
            String text = file.getContentAsString(StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
            for (String word : new String[] {"queries", "barchart"}) {
                assertFalse(text.contains(word), file.getFilename() + " has \"" + word + "\"");
            }
        }
        // The Results page: no Statistics dialog, and not the chart library, which only the chart of the queries used there.
        String results = files.getResource("classpath:/static/myresults.html").getContentAsString(StandardCharsets.UTF_8);
        assertFalse(results.contains("Statistics</h4>"), "a Statistics dialog");
        assertFalse(results.contains("id=\"popup\""), "the dialog of the Statistics button");
        assertFalse(results.contains("chart.umd"), "the chart library");
        assertTrue(results.contains("id=\"infoMetrics\""), "the information loss stays");
    }

    private static MockHttpServletRequestBuilder query(String min, String max) {
        return post("/action/getresultsstatisticsqueries").param("identifiers[]", "age").param("min[]", min)
                .param("max[]", max).param("distinct[]", "null");
    }

    private static void refused(MockHttpServletResponse r) throws Exception {
        assertEquals(400, r.getStatus(), r.getContentAsString());
        JSONObject answer = (JSONObject) new JSONParser().parse(r.getContentAsString(StandardCharsets.UTF_8));
        assertEquals("Fail", answer.get("Status"));
        assertEquals(NOT_AVAILABLE, answer.get("Message"));
        assertEquals(2, answer.size(), answer.toString()); // nothing counted
    }

    private MockHttpServletResponse call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.session(session)).andReturn().getResponse();
    }

    private static void ok(MockHttpServletResponse r) throws Exception {
        assertEquals(200, r.getStatus(), r.getContentAsString());
    }

    private void load() throws Exception {
        String rows = IntStream.range(0, 60).mapToObj(i -> "Maria" + i + "," + (i * 4 % 50))
                .collect(Collectors.joining("\n", "name,age\n", "\n"));
        ok(mvc.perform(multipart("/loadData").file(new MockMultipartFile("file", "data.csv", "text/csv", rows.getBytes()))
                .param("datasetType", "tabular").param("del", ",").param("columnsType", "{\"name\":\"string\",\"age\":\"int\"}")
                .session(session)).andReturn().getResponse());
    }

    private void run() throws Exception {
        ok(call(post("/generateHierarchy").param("attribute", "age").param("hierName", "hage").param("fanout", "2")
                .param("hierType", "range").param("varType", "int").param("startLimit", "0").param("endLimit", "50").param("step", "10")));
        MockHttpServletResponse r = call(post("/action/algorithmexecution").param("k", "3").param("m", "0").param("algo", "pFlash")
                .param("relations", ",hage"));
        ok(r);
        assertEquals("ok", r.getContentAsString().trim());
    }
}
