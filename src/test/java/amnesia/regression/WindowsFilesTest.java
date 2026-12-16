package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import controller.LogoutListener;
import java.io.File;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
 * What was found testing the installed 2.1.0-rc.2 on Windows, in the files that Amnesia saves and keeps:
 * the name of a saved file when the dataset has a Greek name, a comma or an accent; decimals of a column that is not
 * anonymized, cut in the table of the results and, with a demographic hierarchy, in the saved file; the working copy
 * of the data that stayed on the disk after Amnesia was closed, because a file was left open (Windows does not delete
 * an open file); and hierarchy files whose extension is in capitals.
 */
@SpringBootTest(properties = {
        "amnesia.security.token=windows-files-token-000000000001",
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-windows-files-tests"
})
class WindowsFilesTest {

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
        org.springframework.util.FileSystemUtils.deleteRecursively(folder());
    }

    // ---- the name of a saved file ---------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"ασθενείς.csv", "ασθενείς 2026.csv", "été.csv", "données 数据.csv", "a,b;c.csv", "o'neil (1).csv", "my data.csv", "data.csv"})
    void theSavedFilesHaveTheNameOfTheDataset(String name) throws Exception {
        load(name, people(), "{\"tag\":\"string\",\"age\":\"int\",\"weight\":\"double\"}");
        run();
        ok(call(post("/action/setselectednode").param("selectednode", "1")));
        ok(call(post("/action/getanondataset").param("start", "0").param("length", "10"))); // what the Results page does

        MockHttpServletResponse saved = call(get("/action/saveanonymizedataset").param("spreadsheet", "false"));
        ok(saved);
        assertEquals("anonymized_" + name, nameIn(saved));
        MockHttpServletResponse rules = call(get("/action/savenonymizationrules"));
        ok(rules);
        assertEquals("anonymized_rules_" + name, nameIn(rules));
        MockHttpServletResponse hierarchy = call(get("/action/savehierarchy"));
        ok(hierarchy);
        assertEquals("range_hier_hage.json", nameIn(hierarchy));
    }

    /** One header, in ASCII, with the name encoded in UTF-8: what a browser reads the same in every Windows. */
    private static String nameIn(MockHttpServletResponse r) {
        List<String> headers = r.getHeaders("Content-disposition").stream().map(String::valueOf).toList();
        assertEquals(1, headers.size(), headers.toString());
        String header = headers.get(0);
        assertTrue(header.chars().allMatch(c -> c >= 0x20 && c < 0x7F), header);
        assertTrue(header.startsWith("attachment; filename=\""), header);
        String mark = "filename*=UTF-8''";
        assertTrue(header.contains(mark), header);
        return URLDecoder.decode(header.substring(header.indexOf(mark) + mark.length()).replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    // ---- decimals of a column that is not anonymized ------------------------------------------

    /** The table of the results showed 50.25 as 50. The saved file had it. */
    @Test
    void decimalsInTheTableOfTheResults() throws Exception {
        load("data.csv", people(), "{\"tag\":\"string\",\"age\":\"int\",\"weight\":\"double\"}");
        run();
        ok(call(post("/action/setselectednode").param("selectednode", "1")));
        assertDecimals(table(), saved());
    }

    /** With a demographic hierarchy the saved file had them cut too: 50.25 was saved as 50. */
    @Test
    void decimalsWithADemographicHierarchy() throws Exception {
        load("data.csv", people(), "{\"tag\":\"string\",\"age\":\"int\",\"weight\":\"double\"}");
        MockHttpServletResponse hierarchy = call(post("/action/generatedemographichierarchy").param("hier", "age").param("country", "Slovenia").param("nodeType", "int"));
        ok(hierarchy);
        assertEquals("OK", hierarchy.getContentAsString().trim());
        MockHttpServletResponse r = call(post("/action/algorithmexecution").param("k", "5").param("m", "0").param("algo", "demographic")
                .param("relations", ",demographic_age_Slovenia,"));
        ok(r);
        assertEquals("ok", r.getContentAsString().trim());
        assertDecimals(table(), saved());
    }

    /** Every record keeps its weight, as it is in the file of the dataset: T7 has 57.5, T8 has 58.25. */
    private static void assertDecimals(JSONArray table, List<String[]> saved) {
        assertEquals(40, table.size());
        for (Object row : table) {
            JSONObject record = (JSONObject) row;
            assertEquals(weightOf(Integer.parseInt(((String) record.get("tag")).substring(1))), ((Number) record.get("weight")).doubleValue(), record.toString());
        }
        assertEquals(40, saved.size());
        for (String[] record : saved) {
            assertEquals(weightOf(Integer.parseInt(record[0].substring(1))), Double.parseDouble(record[2]), String.join(",", record));
        }
    }

    // ---- nothing stays open ----------------------------------------------------------------------

    /**
     * A dataset that cannot be loaded (a text in a column of integers): its file stayed open, so on Windows the folder
     * of the session could not be deleted when Amnesia was closed, and the data stayed on the disk. (On Linux an open
     * file can be deleted: there this test passes with or without the fix.)
     */
    @Test
    void theFolderIsDeletedAfterADatasetThatCouldNotBeLoaded() throws Exception {
        String rows = "tag,age\nT1,20\nT2,twenty\nT3,30\n";
        ok(mvc.perform(multipart("/action/upload").file(new MockMultipartFile("file", "δεδομένα.csv", "text/csv", rows.getBytes(StandardCharsets.UTF_8)))
                .param("data", "true").session(session)).andReturn().getResponse());
        ok(call(post("/action/getexampledataset")));
        ok(call(post("/action/getsmalldataset").param("del", ",").param("datatype", "tabular").param("delset", "")));
        MockHttpServletResponse failed = call(post("/action/loaddataset").param("vartypes", "string", "int").param("checkColumns", "true", "true"));
        assertNotEquals(200, failed.getStatus(), "\"twenty\" is not an integer");
        assertTrue(new File(folder(), "δεδομένα.csv").isFile());

        LogoutListener.delete(folder().getAbsolutePath()); // what the end of the session does
        assertFalse(folder().exists(), "left: " + java.util.Arrays.toString(folder().list()));
    }

    /** The same after everything that the pages save: the dataset, the rules and a hierarchy. */
    @Test
    void theFolderIsDeletedAfterSaving() throws Exception {
        load("δεδομένα.csv", people(), "{\"tag\":\"string\",\"age\":\"int\",\"weight\":\"double\"}");
        run();
        ok(call(post("/action/setselectednode").param("selectednode", "1")));
        ok(call(post("/action/getanondataset").param("start", "0").param("length", "10")));
        ok(call(get("/action/saveanonymizedataset").param("spreadsheet", "true")));
        ok(call(get("/action/savenonymizationrules")));
        ok(call(get("/action/savehierarchy")));
        assertTrue(folder().list().length >= 3, List.of(folder().list()).toString());

        LogoutListener.delete(folder().getAbsolutePath());
        assertFalse(folder().exists(), "left: " + java.util.Arrays.toString(folder().list()));
    }

    // ---- hierarchy files in capitals -----------------------------------------------------------

    /** H.JSON is a .json: Windows does not tell them apart, and the page accepts it now. */
    @ParameterizedTest
    @ValueSource(strings = {"hage.json", "HAGE.JSON", "Hage.Json"})
    void aHierarchyFileWithAnExtensionInCapitals(String name) throws Exception {
        load("data.csv", people(), "{\"tag\":\"string\",\"age\":\"int\",\"weight\":\"double\"}");
        run();
        byte[] file = call(get("/action/savehierarchy")).getContentAsByteArray();
        ok(call(post("/action/deletehier")));

        ok(mvc.perform(multipart("/action/upload").file(new MockMultipartFile("file", name, "application/json", file))
                .param("data", "false").session(session)).andReturn().getResponse());
        MockHttpServletResponse loaded = call(post("/action/loadhierarchy").param("filename", name));
        ok(loaded);
        assertEquals("OK", loaded.getContentAsString().trim());
    }

    // ---- calls ---------------------------------------------------------------------------------

    private static double weightOf(int i) {
        return 50 + i + (i % 2 == 0 ? 0.25 : 0.5);
    }

    /** 40 records: 8 ages of 5 records each, and a weight with decimals that no hierarchy generalizes. */
    private static String people() {
        return IntStream.range(0, 40).mapToObj(i -> "T" + i + "," + (20 + (i % 8) * 5) + "," + weightOf(i))
                .collect(Collectors.joining("\n", "tag,age,weight\n", "\n"));
    }

    private void load(String name, String rows, String types) throws Exception {
        ok(mvc.perform(multipart("/loadData").file(new MockMultipartFile("file", name, "text/csv", rows.getBytes(StandardCharsets.UTF_8)))
                .param("datasetType", "tabular").param("del", ",").param("columnsType", types)
                .session(session)).andReturn().getResponse());
    }

    /** k-anonymity with a range hierarchy of the age. */
    private void run() throws Exception {
        ok(call(post("/generateHierarchy").param("attribute", "age").param("hierName", "hage").param("fanout", "2")
                .param("hierType", "range").param("varType", "int").param("startLimit", "0").param("endLimit", "100").param("step", "10")));
        MockHttpServletResponse r = call(post("/action/algorithmexecution").param("k", "5").param("m", "0").param("algo", "pFlash")
                .param("relations", ",hage,"));
        ok(r);
        assertEquals("ok", r.getContentAsString().trim());
    }

    /** The anonymized dataset, as the Results page shows it. */
    private JSONArray table() throws Exception {
        MockHttpServletResponse r = call(post("/action/getanondataset").param("start", "0").param("length", "40"));
        ok(r);
        return (JSONArray) ((JSONObject) new JSONParser().parse(r.getContentAsString(StandardCharsets.UTF_8))).get("dataAnon");
    }

    /** The records of the file that Save to Local Disk writes. */
    private List<String[]> saved() throws Exception {
        MockHttpServletResponse r = call(get("/action/saveanonymizedataset").param("spreadsheet", "false"));
        ok(r);
        return Stream.of(r.getContentAsString(StandardCharsets.UTF_8).trim().split("\\R")).skip(1).map(line -> line.split(",")).toList();
    }

    private MockHttpServletResponse call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.session(session)).andReturn().getResponse();
    }

    private static void ok(MockHttpServletResponse r) throws Exception {
        assertEquals(200, r.getStatus(), r.getContentAsString(StandardCharsets.UTF_8));
    }

    private File folder() {
        return Path.of(controller.AppCon.storageRoot, session.getId()).toFile();
    }
}
