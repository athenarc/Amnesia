package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Save to Local Disk and Save Rules before a solution is chosen: the Results page could be opened after the
 * algorithm, without a solution of the graph, and both failed in the back end (NullPointerException). Nothing is saved
 * then, and the back end says why.
 */
@SpringBootTest(properties = {
        "amnesia.security.token=save-without-solution-token-0001",
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-save-without-solution-tests"
})
class SaveWithoutSolutionTest {

    private static final String NO_SOLUTION = "There is no anonymized dataset yet";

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
    void withoutAnAlgorithm() throws Exception {
        load();
        refused();
    }

    @Test
    void withImportedRules() throws Exception {
        load();
        MockMultipartHttpServletRequestBuilder rules = multipart("/loadAnonRules");
        rules.file(new MockMultipartFile("rules", "rules.txt", "text/plain", "Anonymization rules:\nage\n20->0-50\n\n".getBytes()));
        ok(mvc.perform(rules.session(session)).andReturn().getResponse());
        MockHttpServletResponse saved = call(get("/action/saveanonymizedataset"));
        ok(saved);
        assertTrue(saved.getContentAsString(StandardCharsets.UTF_8).contains("0-50"), saved.getContentAsString());
        error(call(get("/action/savenonymizationrules")), "The rules were imported from a file");
    }

    @Test
    void beforeASolutionIsChosen() throws Exception {
        load();
        run();
        refused();
        ok(call(post("/action/deletesuppress"))); // what the page of the solution graph does when it opens
        refused();
    }

    @Test
    void afterASolutionIsChosen() throws Exception {
        load();
        run();
        refused();
        ok(call(post("/action/setselectednode").param("selectednode", "3")));
        ok(call(post("/action/getanondataset").param("start", "0").param("length", "10"))); // what the Results page does
        MockHttpServletResponse saved = call(get("/action/saveanonymizedataset"));
        ok(saved);
        assertTrue(saved.getHeader("Content-disposition").contains("anonymized_data.csv"), saved.getHeader("Content-disposition"));
        assertEquals(61, saved.getContentAsString(StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank()).count());
        MockHttpServletResponse rules = call(get("/action/savenonymizationrules"));
        ok(rules);
        assertTrue(rules.getContentAsString(StandardCharsets.UTF_8).contains("age"), rules.getContentAsString());
    }



    /** Neither the dataset nor the rules. */
    private void refused() throws Exception {
        error(call(get("/action/saveanonymizedataset")), NO_SOLUTION);
        error(call(get("/action/savenonymizationrules")), NO_SOLUTION);
    }

    private static void error(MockHttpServletResponse r, String message) throws Exception {
        assertEquals(400, r.getStatus(), r.getContentAsString());
        JSONObject answer = (JSONObject) new JSONParser().parse(r.getContentAsString(StandardCharsets.UTF_8));
        assertEquals("Fail", answer.get("Status"));
        assertTrue(answer.get("Message").toString().contains(message), answer.toString());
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

    /** The algorithm, as the Algorithms page runs it: the page then opens the solution graph. */
    private void run() throws Exception {
        ok(call(post("/generateHierarchy").param("attribute", "age").param("hierName", "hage").param("fanout", "2")
                .param("hierType", "range").param("varType", "int").param("startLimit", "0").param("endLimit", "50").param("step", "10")));
        MockHttpServletResponse r = call(post("/action/algorithmexecution").param("k", "3").param("m", "0").param("algo", "pFlash")
                .param("relations", ",hage"));
        ok(r);
        assertEquals("ok", r.getContentAsString().trim());
    }
}
