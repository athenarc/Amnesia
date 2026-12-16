package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import amnesia.config.OnlineServices;
import dataverse.DataverseConnection;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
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
import zenodo.ZenodoConnection;

/**
 * Saving in Zenodo and Dataverse: only masked or anonymized data, after the user confirmed it, without
 * map.txt, and a failure is an error. No connection is made: the two connectors are replaced.
 */
@SpringBootTest(properties = {
        "amnesia.security.token=online-save-token-0000000000001",
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-online-save-tests"
})
class OnlineSaveTest {

    enum Service { ZENODO, DATAVERSE }

    @Autowired
    WebApplicationContext context;

    private MockMvc mvc;
    private MockHttpSession session;
    private MockedStatic<ZenodoConnection> zenodo;
    private MockedStatic<DataverseConnection> dataverse;
    private final List<String> calls = new ArrayList<>();
    private String name;
    private byte[] sent;
    private String fails = "";

    @BeforeEach
    void start() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        session = new MockHttpSession(null, java.util.UUID.randomUUID().toString()); // the name of its folder
        new OnlineServices(true);
        zenodo = mockStatic(ZenodoConnection.class);
        zenodo.when(() -> ZenodoConnection.createDeposition(any(), any(), any(), any(), any(), any(), any(), any())).thenAnswer(i -> {
            calls.add("draft");
            return fails.equals("draft") ? null : 1L;
        });
        zenodo.when(() -> ZenodoConnection.uploadFileToDeposition(any(), anyString(), anyString(), any())).thenAnswer(i -> {
            calls.add("upload");
            sent = Files.readAllBytes(Path.of(i.getArgument(1, String.class))); // fails if it does not exist
            name = i.getArgument(2);
            return !fails.equals("upload");
        });
        zenodo.when(() -> ZenodoConnection.publishDeposition(any(), any())).thenAnswer(i -> {
            calls.add("publish");
            return !fails.equals("publish");
        });
        zenodo.when(ZenodoConnection::getErrorMessage).thenReturn("REASON");
        dataverse = mockStatic(DataverseConnection.class);
        dataverse.when(() -> DataverseConnection.uploadFile(any(), any(), any(), anyString(), any())).thenAnswer(i -> {
            calls.add("dataverse");
            Path file = Path.of(i.getArgument(3, String.class));
            sent = Files.readAllBytes(file);
            name = file.getFileName().toString();
            if (fails.equals("dataverse")) {
                throw new IOException("Server returned non-OK status: 401");
            }
            if (fails.equals("address")) {
                throw new IllegalArgumentException("The address of the Dataverse server must start with https://");
            }
            return !fails.equals("false");
        });
    }

    @AfterEach
    void stop() {
        zenodo.close();
        dataverse.close();
        new OnlineServices(false);
        // Best effort: the database of a disk dataset can still be open. The names of the folders are never used again.
        org.springframework.util.FileSystemUtils.deleteRecursively(Path.of(controller.AppCon.storageRoot, session.getId()).toFile());
    }

    // ---- masked data ---------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"tabular,ZENODO", "tabular,DATAVERSE", "Disk,ZENODO", "RelSet,ZENODO", "set,ZENODO"})
    void maskedData(String type, Service service) throws Exception {
        load(type);
        mask(type);
        from("mydataset.html");
        JSONObject asked = ask();
        assertEquals("masked", asked.get("content"));
        assertTrue(asked.get("notes").toString().contains("not anonymous"), asked.toString());
        saved(service, "mydataset.html");
        Map<String, String> files = unzip(sent);
        assertFalse(files.containsKey("map.txt"), files.keySet().toString());
        assertEquals(List.of("data.csv"), List.copyOf(files.keySet()));
        String text = files.get("data.csv");
        assertTrue(text.contains("*"), text);
        assertFalse(text.contains("Maria"), text);
        assertEquals(61, text.lines().filter(l -> !l.isBlank()).count(), text);
        assertEquals(service == Service.ZENODO ? "mine.csv.zip" : "masked_files.zip", name);
        // the owner of the data still gets map.txt
        MockHttpServletResponse local = call(get("/action/savedataset"));
        assertTrue(unzip(local.getContentAsByteArray()).containsKey("map.txt"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"tabular", "Disk", "RelSet", "set"})
    void dataThatIsNotMasked(String type) throws Exception {
        load(type);
        from("mydataset.html");
        for (int i = 0; i < 2; i++) {
            refused("Nothing in the dataset is masked");
            // a pattern and positions that match nothing: the pages take it as masking, but nothing has changed
            regex(type, "doesnotmatch");
            mask(type, "[500]", "suffix");
        }
        regex(type, "Maria");
        saved(Service.ZENODO, "mydataset.html");
    }

    /** Of mixed data, also when only the set is masked. */
    @ParameterizedTest
    @ValueSource(strings = {"regex", "mask"})
    void onlyTheSetIsMasked(String way) throws Exception {
        load("RelSet");
        from("mydataset.html");
        refused("Nothing in the dataset is masked");
        maskTheSet(way, "doesnotmatch", "[500]", "suffix");
        refused("Nothing in the dataset is masked");
        maskTheSet(way, "bread", "[0,1]", "prefix");
        saved(Service.ZENODO, "mydataset.html");
        assertFalse(unzip(sent).get("data.csv").contains("bread"));
    }

    private void maskTheSet(String way, String regex, String positions, String option) throws Exception {
        MockHttpServletRequestBuilder mask = way.equals("regex")
                ? post("/action/saveregex").param("column", "2").param("char", "*").param("regex", regex)
                : post("/action/savemask").param("column", "2").param("positions", positions).param("char", "*").param("option", option);
        ok(call(mask)); // a set has no example value: it used to answer with an error
    }

    /** Neither has a column without any value. */
    @ParameterizedTest
    @CsvSource({"tabular,mask", "tabular,regex", "Disk,mask", "Disk,regex", "RelSet,mask", "RelSet,regex"})
    void maskingAColumnWithoutValues(String type, String way) throws Exception {
        boolean mixed = type.equals("RelSet");
        load(type, (mixed ? "name,note,items\n" : "name,note\n") + IntStream.range(0, 8)
                .mapToObj(i -> "Maria" + i + "," + (mixed ? ",bread|beer" : "")).collect(Collectors.joining("\n")) + "\n",
                "{\"name\":\"string\",\"note\":\"string\"" + (mixed ? ",\"items\":\"set\"" : "") + "}");
        ok(call(way.equals("mask")
                ? post("/action/savemask").param("column", "1").param("positions", "[0]").param("char", "*").param("option", "prefix")
                : post("/action/saveregex").param("column", "1").param("char", "*").param("regex", ".")));
        from("mydataset.html");
        refused("Nothing in the dataset is masked");
        mask(type);
        saved(Service.ZENODO, "mydataset.html");
    }

    /** Of disk datasets, the rows are read in four parts: with fewer than four rows it never ended. */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 7, 9, 13})
    @org.junit.jupiter.api.Timeout(value = 30, threadMode = org.junit.jupiter.api.Timeout.ThreadMode.SAME_THREAD)
    void fewRows(int rows) throws Exception {
        load("Disk", "name,age\n" + IntStream.range(0, rows).mapToObj(i -> "Maria" + i + "," + i).collect(Collectors.joining("\n")) + "\n",
                "{\"name\":\"string\",\"age\":\"int\"}");
        mask("Disk", "[0]", "prefix");
        from("mydataset.html");
        saved(Service.ZENODO, "mydataset.html");
        List<String> ages = unzip(sent).get("data.csv").lines().skip(1).filter(l -> !l.isBlank()).map(l -> l.split(",")[2]).sorted().toList();
        assertEquals(IntStream.range(0, rows).mapToObj(String::valueOf).sorted().toList(), ages);
    }

    /** The export of a table hides its errors: what is left of it, or of an earlier one, must not be sent. */
    @ParameterizedTest
    @ValueSource(strings = {"tabular", "Disk", "RelSet", "set"})
    void aFileThatCannotBeMade(String type) throws Exception {
        load(type);
        mask(type);
        from("mydataset.html");
        saved(Service.ZENODO, "mydataset.html");
        Path map = Path.of((String) session.getAttribute("inputpath")).resolve("map.txt");
        Files.delete(map);
        Files.createDirectory(map);
        for (Service service : Service.values()) {
            calls.clear();
            error(save(service, "masked"), 500, "could not be made");
            assertEquals(List.of(), calls);
        }
    }

    @Test
    void maskingIsForOneDataset() throws Exception {
        load("tabular");
        mask("tabular");
        load("tabular");
        from("mydataset.html");
        refused("Nothing in the dataset is masked");
    }

    // ---- anonymized data -----------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"tabular,ZENODO,myresults.html", "tabular,DATAVERSE,myanonymizeddataset.html", "Disk,ZENODO,myresults.html",
        "RelSet,ZENODO,myresults.html", "set,DATAVERSE,myresults.html"})
    void anonymizedData(String type, Service service, String page) throws Exception {
        load(type);
        anonymize(type);
        from(page);
        assertEquals("anonymized", ask().get("content"));
        saved(service, page);
        MockHttpServletResponse local = call(get("/action/saveanonymizedataset"));
        assertEquals(lines(local.getContentAsByteArray()), lines(sent));
        assertEquals(service == Service.ZENODO ? "mine.csv" : "anonymized_data.csv", name);
    }

    @Test
    void importedRules() throws Exception {
        load("tabular");
        MockMultipartHttpServletRequestBuilder rules = multipart("/loadAnonRules");
        rules.file(new MockMultipartFile("rules", "rules.txt", "text/plain", "Anonymization rules:\nage\n20->0-50\n\n".getBytes()));
        ok(call(rules));
        from("myresults.html");
        JSONObject asked = ask();
        assertEquals("anonymized", asked.get("content"));
        assertTrue(asked.get("notes").toString().contains("k was not checked"), asked.toString());
        saved(Service.ZENODO, "myresults.html");
        assertTrue(new String(sent, StandardCharsets.UTF_8).contains("*****"));
    }

    @Test
    void nothingAnonymized() throws Exception {
        load("tabular");
        for (String page : List.of("myresults.html", "myanonymizeddataset.html")) {
            from(page);
            refused("There is no anonymized dataset");
        }
    }

    /** A file of an earlier export must not be sent in place of one that could not be made. */
    @Test
    void anEarlierExport() throws Exception {
        load("tabular");
        anonymize("tabular");
        from("myresults.html");
        saved(Service.ZENODO, "myresults.html");
        assertTrue(Files.exists(Path.of((String) session.getAttribute("inputpath"), "anonymized_data.csv")));
        session.setAttribute("anondata", org.mockito.Mockito.mock(anonymizeddataset.AnonymizedDataset.class)); // makes no file
        for (Service service : Service.values()) {
            calls.clear();
            error(save(service, "anonymized"), 500, "could not be made");
            assertEquals(List.of(), calls);
        }
    }

    // ---- confirmation --------------------------------------------------------------------------

    @ParameterizedTest
    @EnumSource
    void onlyWhatWasConfirmed(Service service) throws Exception {
        load("tabular");
        mask("tabular");
        anonymize("tabular");
        from("myresults.html");
        for (String confirmed : new String[] {null, "", "masked", "yes"}) {
            error(save(service, confirmed), 400, "confirm first");
        }
        from("mydataset.html");
        error(save(service, "anonymized"), 400, "confirm first");
        assertEquals(List.of(), calls);
        saved(service, "mydataset.html");
    }

    /** The page the user came from is not kept for the next dataset. */
    @ParameterizedTest
    @EnumSource
    void theNextDataset(Service service) throws Exception {
        load("tabular");
        mask("tabular");
        from("mydataset.html");
        ask();
        load("tabular");
        mask("tabular");
        refused("Choose first what to save");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "index.html", "https://example.org/"})
    void anotherPage(String page) throws Exception {
        load("tabular");
        mask("tabular");
        from(page);
        refused("Choose first what to save");
    }

    @Test
    void withoutADataset() throws Exception {
        from("mydataset.html");
        refused("There is no dataset");
    }

    @Test
    void onlineServicesAreOff() throws Exception {
        load("tabular");
        mask("tabular");
        from("mydataset.html");
        new OnlineServices(false);
        refused("turned off");
    }

    // ---- failures ------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"draft,Nothing was saved in Zenodo. REASON", "upload,An empty draft stays in your Zenodo account",
        "publish,did not confirm the publication"})
    void aFailureOfZenodo(String step, String message) throws Exception {
        load("tabular");
        mask("tabular");
        from("mydataset.html");
        fails = step;
        error(save(Service.ZENODO, "masked"), 502, message);
        assertEquals(List.of("draft", "upload", "publish").subList(0, List.of("draft", "upload", "publish").indexOf(step) + 1), calls);
    }

    @ParameterizedTest
    @CsvSource({"dataverse,502,was not saved in Dataverse", "false,502,was not saved in Dataverse", "address,400,must start with https"})
    void aFailureOfDataverse(String how, int status, String message) throws Exception {
        load("tabular");
        mask("tabular");
        from("mydataset.html");
        fails = how;
        error(save(Service.DATAVERSE, "masked"), status, message);
    }

    /** A step of the Zenodo wizard, before the file is saved. */
    @ParameterizedTest
    @ValueSource(strings = {"tabular", "Disk", "RelSet", "set"})
    void theSimilarFiles(String type) throws Exception {
        zenodo.when(() -> ZenodoConnection.getDepositionFiles(any())).thenReturn(Map.of());
        load(type);
        mask(type);
        from("mydataset.html");
        ok(call(post("/action/getsimilarzenodofiles").param("usertoken", "t").param("filename", "f").param("title", "t").param("keywords", "k")));
        saved(Service.ZENODO, "mydataset.html");
    }

    // ---- calls ---------------------------------------------------------------------------------

    private MockHttpServletResponse call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.session(session)).andReturn().getResponse();
    }

    private MockHttpServletResponse call(MockMultipartHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.session(session)).andReturn().getResponse();
    }

    private static void ok(MockHttpServletResponse r) throws Exception {
        assertEquals(200, r.getStatus(), r.getContentAsString());
    }

    private void from(String page) throws Exception {
        ok(call(post("/action/saveurltoreturn").param("url", page)));
    }

    private JSONObject ask() throws Exception {
        MockHttpServletResponse r = call(post("/action/onlinesave"));
        ok(r);
        JSONObject answer = (JSONObject) new JSONParser().parse(r.getContentAsString(StandardCharsets.UTF_8));
        assertTrue(answer.get("file").toString().length() > 3);
        assertTrue(answer.get("notes") instanceof JSONArray);
        return answer;
    }

    private MockHttpServletResponse save(Service service, String confirmed) throws Exception {
        MockHttpServletRequestBuilder r = service == Service.DATAVERSE
                ? post("/action/savefiletodataverse").param("descr", "d").param("server_url", "https://x/").param("dataset_id", "doi:1")
                : post("/action/savefiletozenodo").param("author", "a").param("affiliation", "a").param("filename", "mine.csv")
                        .param("title", "t").param("description", "d").param("contributors", "c").param("keywords", "k");
        r.param("usertoken", "t");
        return call(confirmed == null ? r : r.param("confirmed", confirmed));
    }

    private void saved(Service service, String page) throws Exception {
        calls.clear();
        MockHttpServletResponse r = save(service, ask().get("content").toString());
        ok(r);
        assertEquals(page, r.getContentAsString());
        assertEquals(service == Service.ZENODO ? List.of("draft", "upload", "publish") : List.of("dataverse"), calls);
    }

    private static void error(MockHttpServletResponse r, int status, String message) throws Exception {
        assertEquals(status, r.getStatus(), r.getContentAsString());
        JSONObject answer = (JSONObject) new JSONParser().parse(r.getContentAsString(StandardCharsets.UTF_8));
        assertEquals("Fail", answer.get("Status"));
        assertTrue(answer.get("Message").toString().contains(message), answer.toString());
    }

    private void refused(String message) throws Exception {
        error(call(post("/action/onlinesave")), 400, message);
        for (Service service : Service.values()) {
            for (String confirmed : List.of("masked", "anonymized")) {
                error(save(service, confirmed), 400, message);
            }
        }
        assertEquals(List.of(), calls);
    }

    private void load(String type) throws Exception {
        String head = switch (type) {
            case "set" -> "items";
            case "RelSet" -> "name,age,items";
            default -> "name,age";
        };
        String rows = IntStream.range(0, 60).mapToObj(i -> switch (type) {
            case "set" -> "Maria" + i % 3 + "|bread";
            case "RelSet" -> "Maria" + i + "," + (i * 4 % 50) + ",bread|beer";
            default -> "Maria" + i + "," + (i * 4 % 50);
        }).collect(Collectors.joining("\n", head + "\n", "\n"));
        load(type, rows, switch (type) {
            case "set" -> "{\"items\":\"set\"}";
            case "RelSet" -> "{\"name\":\"string\",\"age\":\"int\",\"items\":\"set\"}";
            default -> "{\"name\":\"string\",\"age\":\"int\"}";
        });
    }

    private void load(String type, String rows, String types) throws Exception {
        MockMultipartHttpServletRequestBuilder r = multipart("/loadData");
        r.file(new MockMultipartFile("file", "data.csv", "text/csv", rows.getBytes()));
        r.param("datasetType", type).param("del", type.equals("set") ? "|" : ",").param("delSet", "|").param("columnsType", types);
        ok(call(r));
    }

    private void mask(String type) throws Exception {
        mask(type, "[0,1,2,3,4,5]", "prefix");
    }

    private void mask(String type, String positions, String option) throws Exception {
        ok(call(post("/action/savemask").param("column", "0").param("positions", positions).param("char", "*").param("option", option)));
    }

    private void regex(String type, String regex) throws Exception {
        ok(call(post("/action/saveregex").param("column", "0").param("char", "*").param("regex", regex)));
    }

    private void anonymize(String type) throws Exception {
        List<String> columns = switch (type) {
            case "set" -> List.of("items");
            case "RelSet" -> List.of("age", "items");
            default -> List.of("age");
        };
        for (String c : columns) {
            MockHttpServletRequestBuilder h = post("/generateHierarchy").param("attribute", c).param("hierName", "h" + c).param("fanout", "2");
            ok(call(c.equals("age") ? h.param("hierType", "range").param("varType", "int").param("startLimit", "0").param("endLimit", "50")
                    .param("step", "10") : h.param("hierType", "distinct").param("varType", "string").param("sorting", "alphabetical")));
        }
        ok(call(post("/anonymization").param("k", "3").param("m", "2").param("bind",
                columns.stream().map(c -> "\"" + c + "\":\"h" + c + "\"").collect(Collectors.joining(",", "{", "}")))));
        if (type.equals("tabular")) {
            ok(call(post("/getSolution").param("sol", "[3]")));
        }
    }

    private static List<String> lines(byte[] text) {
        return new String(text, StandardCharsets.UTF_8).lines().sorted().toList();
    }

    private static Map<String, String> unzip(byte[] zip) throws IOException {
        Map<String, String> files = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                files.put(e.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        assertFalse(files.isEmpty());
        return files;
    }
}
