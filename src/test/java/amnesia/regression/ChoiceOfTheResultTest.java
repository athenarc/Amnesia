package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * What the pages are told about the result (reported by the testers of 2.1.0-rc.1 on Windows): whether
 * there is a graph of solutions to choose from, and what the anonymized dataset is. The Solution Graph page was empty
 * with nothing about the reason, the Results page said nothing about how its anonymized dataset was chosen, and the
 * graph of an earlier run was offered after a run of an algorithm that has none.
 */
@SpringBootTest(properties = {
        "amnesia.security.token=choice-of-the-result-token-00001",
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-choice-of-the-result-tests"
})
class ChoiceOfTheResultTest {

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

    /** The pages ask this first. Without a dataset it failed (NullPointerException), and they could say nothing else. */
    @Test
    void withoutADataset() throws Exception {
        JSONObject exists = exists();
        assertNull(exists.get("originalExists"));
        assertNull(exists.get("anonExists"));
        assertNull(exists.get("result"));
        assertEquals(false, exists.get("graph"));
        assertEquals("", graph());
        assertEquals(0L, steps().get("graph"));
    }

    @Test
    void aDatasetWithoutAnAlgorithm() throws Exception {
        load();
        JSONObject exists = exists();
        assertEquals("true", exists.get("originalExists"));
        assertEquals("noalgo", exists.get("anonExists"));
        assertNull(exists.get("result"));
        assertEquals(false, exists.get("graph"));
        assertEquals("", graph());
    }

    @Test
    void aSolutionOfTheGraph() throws Exception {
        load();
        run();
        JSONObject exists = exists();
        assertEquals(true, exists.get("graph"));
        assertNull(exists.get("anonExists"), "no solution is chosen yet");
        assertNull(exists.get("result"));
        assertTrue(nodes(graph()) > 3, graph());
        assertEquals(1L, steps().get("graph"));

        ok(call(post("/action/setselectednode").param("selectednode", "1,0")));
        exists = exists();
        assertEquals("true", exists.get("anonExists"));
        assertEquals("solution", exists.get("result"));
        assertEquals("1,0", exists.get("solution"));
        assertEquals(List.of("age", "city"), exists.get("solutionColumns"), "the columns of the levels, in their order");
        assertEquals(true, exists.get("graph"));

        // Close in the statistics of a solution, and opening the graph again: no solution is chosen.
        ok(call(post("/action/deletesuppress")));
        exists = exists();
        assertNull(exists.get("anonExists"));
        assertNull(exists.get("result"));
        assertNull(exists.get("solution"));
        assertEquals(true, exists.get("graph"));
    }

    /** After Apply in the check of the dataset there is a result, and no graph to choose from. */
    @Test
    void theCheckOfTheDatasetApplied() throws Exception {
        load();
        run();
        ok(call(post("/action/checkdataset").param("attributes", "2")));
        ok(call(get("/action/getsourcestatistics").param("kcheck", "5").param("selectedattribute", "2").param("selectedattributenames", "city")));
        ok(call(post("/action/suppress")));
        ok(call(post("/action/applycheck")));
        JSONObject exists = exists();
        assertEquals("true", exists.get("anonExists"));
        assertEquals("check", exists.get("result"));
        assertNull(exists.get("solution"));
        assertEquals(false, exists.get("graph"));
        assertEquals("", graph());
        assertEquals(0L, steps().get("graph"), "the menu does not call the step of the graph done");
    }

    /**
     * The graph of a run stayed in the session. After a run of an algorithm that gives a single result it was still
     * offered, with solutions that were not those of the result.
     */
    @Test
    void theGraphOfAnEarlierRunIsNotOfferedAfterAnotherAlgorithm() throws Exception {
        load();
        run();
        assertTrue(nodes(graph()) > 3, graph());

        ok(call(post("/action/deletehier")));
        MockHttpServletResponse hierarchy = call(post("/action/generatedemographichierarchy").param("hier", "age").param("country", "Slovenia").param("nodeType", "int"));
        ok(hierarchy);
        assertEquals("OK", hierarchy.getContentAsString().trim());
        MockHttpServletResponse r = call(post("/action/algorithmexecution").param("k", "5").param("m", "0").param("algo", "demographic")
                .param("relations", ",demographic_age_Slovenia,"));
        ok(r);
        assertEquals("ok", r.getContentAsString().trim());

        assertEquals("", graph());
        JSONObject exists = exists();
        assertEquals("demographic", exists.get("algorithm"));
        assertEquals("true", exists.get("anonExists"));
        assertEquals("algorithm", exists.get("result"));
        assertEquals(false, exists.get("graph"));
        assertEquals(0L, steps().get("graph"));

        // A run with a graph again: its own graph.
        ok(call(post("/action/deletehier")));
        run();
        assertTrue(nodes(graph()) > 3, graph());
        assertEquals(true, exists().get("graph"));
    }

    // ---- calls ---------------------------------------------------------------------------------

    /** 40 records: 8 ages of 5 records each; Athens 18, Patras 18, Volos 4. */
    private void load() throws Exception {
        String rows = IntStream.range(0, 40).mapToObj(i -> "T" + i + "," + (20 + (i % 8) * 5) + "," + (i < 18 ? "Athens" : i < 36 ? "Patras" : "Volos"))
                .collect(Collectors.joining("\n", "tag,age,city\n", "\n"));
        ok(mvc.perform(multipart("/loadData").file(new MockMultipartFile("file", "data.csv", "text/csv", rows.getBytes()))
                .param("datasetType", "tabular").param("del", ",").param("columnsType", "{\"tag\":\"string\",\"age\":\"int\",\"city\":\"string\"}")
                .session(session)).andReturn().getResponse());
    }

    /** k-anonymity, as the Algorithms page runs it: it has a graph of solutions. */
    private void run() throws Exception {
        ok(call(post("/generateHierarchy").param("attribute", "age").param("hierName", "hage").param("fanout", "2")
                .param("hierType", "range").param("varType", "int").param("startLimit", "0").param("endLimit", "100").param("step", "10")));
        ok(call(post("/generateHierarchy").param("attribute", "city").param("hierName", "hcity").param("fanout", "2")
                .param("hierType", "distinct").param("varType", "string").param("sorting", "alphabetical")));
        MockHttpServletResponse r = call(post("/action/algorithmexecution").param("k", "5").param("m", "0").param("algo", "pFlash")
                .param("relations", ",hage,hcity"));
        ok(r);
        assertEquals("ok", r.getContentAsString().trim());
    }

    private String graph() throws Exception {
        MockHttpServletResponse r = call(get("/action/getsolutiongraph"));
        ok(r);
        return r.getContentAsString(StandardCharsets.UTF_8);
    }

    private static int nodes(String graph) throws Exception {
        return graph.isEmpty() ? 0 : ((JSONArray) ((JSONObject) new JSONParser().parse(graph)).get("nodeList")).size();
    }

    private JSONObject exists() throws Exception {
        return json(call(post("/action/checkdatasetsexistence")));
    }

    /** The steps that the side menu shows as done. */
    private JSONObject steps() throws Exception {
        return json(call(post("/action/highlightsteps")));
    }

    private static JSONObject json(MockHttpServletResponse r) throws Exception {
        ok(r);
        return (JSONObject) new JSONParser().parse(r.getContentAsString(StandardCharsets.UTF_8));
    }

    private MockHttpServletResponse call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.session(session)).andReturn().getResponse();
    }

    private static void ok(MockHttpServletResponse r) throws Exception {
        assertEquals(200, r.getStatus(), r.getContentAsString());
    }
}
