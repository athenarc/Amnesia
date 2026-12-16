package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
 * The check of the dataset ("Check Whether the Dataset Is Anonymous") and an algorithm in the same session, and
 * Save after its Suppress and Apply. The check replaced the attributes, k and solution of a run, and turned off
 * the graph of every later run, so no solution could be chosen; Save after its Apply failed in the back end.
 */
@SpringBootTest(properties = {
        "amnesia.security.token=check-of-the-dataset-token-00001",
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-check-of-the-dataset-tests"
})
class CheckOfTheDatasetTest {

    private static final int K = 5;

    @Autowired
    WebApplicationContext context;

    private MockMvc mvc;
    private MockHttpSession session;

    @BeforeEach
    void start() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        session = new MockHttpSession(null, java.util.UUID.randomUUID().toString()); // the name of its folder
        load();
    }

    @AfterEach
    void stop() {
        org.springframework.util.FileSystemUtils.deleteRecursively(Path.of(controller.AppCon.storageRoot, session.getId()).toFile());
    }

    @Test
    void checkBeforeARun() throws Exception {
        check("2");
        run();
        assertTrue(nodes(graph()) > 3, graph());
    }

    @Test
    void checkAfterARun() throws Exception {
        run();
        String graph = graph();
        String top = topNode(graph);
        ok(call(post("/action/setselectednode").param("selectednode", top)));
        check("2");
        assertEquals(graph, graph());
        assertEquals("true", exists().get("anonExists"));
        List<List<String>> rows = saved();
        assertEquals(40, rows.size());
        assertTrue(smallestGroup(rows) >= K, rows.toString()); // the solution of the run, with the k of the run
        assertTrue(rows.stream().noneMatch(r -> r.get(2).equals("Volos")), "the city is generalized: " + rows);
    }

    @Test
    void suppressThenClose() throws Exception {
        run();
        String graph = graph();
        check("5");
        suppress();
        ok(call(post("/action/deletesuppress"))); // Close
        assertEquals(graph, graph());
    }

    @Test
    void suppressThenApply() throws Exception {
        check("5");
        suppress();
        ok(call(post("/action/applycheck")));
        assertEquals("true", exists().get("anonExists"));
        List<List<String>> rows = saved();
        assertEquals(36, rows.size());
        assertTrue(rows.stream().noneMatch(r -> r.get(2).equals("Volos")), rows.toString());
        assertTrue(rows.stream().anyMatch(r -> r.get(1).equals("20")), "the ages are not generalized: " + rows);
        // a run after it shows its graph
        run();
        assertTrue(nodes(graph()) > 3, graph());
    }

    @Test
    void suppressAndApplyAfterARun() throws Exception {
        run();
        check("5");
        suppress();
        ok(call(post("/action/applycheck")));
        List<List<String>> rows = saved();
        assertEquals(36, rows.size());
        assertTrue(rows.stream().anyMatch(r -> r.get(2).equals("Athens")), "the check, not the run: " + rows);
    }

    @Test
    void applyWithoutSuppress() throws Exception {
        check("5");
        assertEquals(400, call(post("/action/applycheck")).getStatus());
        assertEquals("noalgo", exists().get("anonExists"));
    }

    @Test
    void aCheckIsNotAnAnonymizedDataset() throws Exception {
        check("5");
        assertEquals("noalgo", exists().get("anonExists"));
        MockHttpServletResponse r = call(get("/action/saveanonymizedataset"));
        assertEquals(400, r.getStatus(), r.getContentAsString());
        assertTrue(r.getContentAsString().contains("There is no anonymized dataset yet"), r.getContentAsString());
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

    /** The algorithm, as the Algorithms page runs it. */
    private void run() throws Exception {
        ok(call(post("/generateHierarchy").param("attribute", "age").param("hierName", "hage").param("fanout", "2")
                .param("hierType", "range").param("varType", "int").param("startLimit", "0").param("endLimit", "100").param("step", "10")));
        ok(call(post("/generateHierarchy").param("attribute", "city").param("hierName", "hcity").param("fanout", "2")
                .param("hierType", "distinct").param("varType", "string").param("sorting", "alphabetical")));
        MockHttpServletResponse r = call(post("/action/algorithmexecution").param("k", String.valueOf(K)).param("m", "0").param("algo", "pFlash")
                .param("relations", ",hage,hcity"));
        ok(r);
        assertEquals("ok", r.getContentAsString().trim());
    }

    /** The check of the city, as the page of the dataset asks for it. */
    private void check(String k) throws Exception {
        ok(call(post("/action/checkdataset").param("attributes", "2")));
        ok(call(get("/action/getsourcestatistics").param("kcheck", k).param("selectedattribute", "2").param("selectedattributenames", "city")));
    }

    private void suppress() throws Exception {
        ok(call(post("/action/suppress")));
    }

    private String graph() throws Exception {
        MockHttpServletResponse r = call(get("/action/getsolutiongraph"));
        ok(r);
        return r.getContentAsString(StandardCharsets.UTF_8);
    }

    private static int nodes(String graph) throws Exception {
        return graph.isEmpty() ? 0 : ((JSONArray) ((JSONObject) new JSONParser().parse(graph)).get("nodeList")).size();
    }

    /** The most generalized solution: safe. */
    private static String topNode(String graph) throws Exception {
        String top = null;
        int highest = -1;
        for (Object node : (JSONArray) ((JSONObject) new JSONParser().parse(graph)).get("nodeList")) {
            String label = ((JSONObject) node).get("label").toString().replaceAll("[\\[\\]\\s]", "");
            int sum = java.util.Arrays.stream(label.split(",")).mapToInt(Integer::parseInt).sum();
            if (sum > highest) {
                highest = sum;
                top = label;
            }
        }
        return top;
    }

    private JSONObject exists() throws Exception {
        MockHttpServletResponse r = call(post("/action/checkdatasetsexistence"));
        ok(r);
        return (JSONObject) new JSONParser().parse(r.getContentAsString(StandardCharsets.UTF_8));
    }

    /** What the Results page shows and saves. */
    private List<List<String>> saved() throws Exception {
        ok(call(post("/action/getanondataset").param("start", "0").param("length", "10")));
        MockHttpServletResponse r = call(get("/action/saveanonymizedataset"));
        ok(r);
        return r.getContentAsString(StandardCharsets.UTF_8).lines().skip(1).filter(l -> !l.isBlank()).map(l -> List.of(l.split(","))).toList();
    }

    private static int smallestGroup(List<List<String>> rows) {
        Map<String, Integer> groups = new HashMap<>();
        rows.forEach(r -> groups.merge(r.get(1) + "|" + r.get(2), 1, Integer::sum));
        assertFalse(groups.isEmpty());
        return groups.values().stream().mapToInt(Integer::intValue).min().getAsInt();
    }

    private MockHttpServletResponse call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.session(session)).andReturn().getResponse();
    }

    private static void ok(MockHttpServletResponse r) throws Exception {
        assertEquals(200, r.getStatus(), r.getContentAsString());
    }
}
