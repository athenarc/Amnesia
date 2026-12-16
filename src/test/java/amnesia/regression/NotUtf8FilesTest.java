package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import data.TextEncoding;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.Charset;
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
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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
 * Datasets that are not UTF-8, as Windows users have them (found testing 2.1.0-rc.2 on Windows). A CSV that Excel saves
 * on a Greek Windows as "CSV (Comma delimited)" is in windows-1253: it was loaded with no message, every Greek letter
 * lost, the columns without names and with the values of one another. "Unicode Text" of Excel (UTF-16) failed with a
 * message about a type, and its file stayed on the disk. Both are refused with what to do, on every way in, and
 * nothing of them stays. "CSV UTF-8" of Excel (with the mark of UTF-8, semicolons and decimal commas) is loaded.
 */
@SpringBootTest(properties = {
        "amnesia.security.token=not-utf8-files-token-00000000001",
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-not-utf8-tests"
})
class NotUtf8FilesTest {

    private static final List<String> COLUMNS = List.of("κωδικός", "όνομα", "ηλικία", "πόλη", "βάρος");
    private static final String TYPES = "{\"κωδικός\":\"int\",\"όνομα\":\"string\",\"ηλικία\":\"int\",\"πόλη\":\"string\",\"βάρος\":\"double\"}";

    /** 40 records, as Excel writes them on a Greek Windows: semicolons, decimal commas, lines that end with CR LF. */
    private static String rows(String separator, String decimal) {
        String[] names = {"Μαρία", "Γιώργος", "Ελένη", "Νίκος"};
        String[] cities = {"Αθήνα", "Θεσσαλονίκη"};
        return IntStream.range(0, 40).mapToObj(i -> String.join(separator, String.valueOf(i + 1), names[i % 4] + i,
                        String.valueOf(20 + i % 30), cities[i % 2], (50 + i) + decimal + "5"))
                .collect(Collectors.joining("\r\n", String.join(separator, COLUMNS) + "\r\n", "\r\n"));
    }

    private static byte[] withMark(int[] mark, byte[] text) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (int b : mark) {
            all.write(b);
        }
        all.writeBytes(text);
        return all.toByteArray();
    }

    /** The files that are refused, and what the user is told. */
    static Stream<Arguments> refused() {
        String text = rows(";", ",");
        return Stream.of(
                Arguments.of("Excel, CSV (Comma delimited), Greek Windows", text.getBytes(Charset.forName("windows-1253")), TextEncoding.NOT_UTF8),
                Arguments.of("ISO-8859-7", text.getBytes(Charset.forName("ISO-8859-7")), TextEncoding.NOT_UTF8),
                Arguments.of("Excel, CSV, western Windows", "id;name\r\n1;José\r\n2;Zoë\r\n".getBytes(Charset.forName("windows-1252")), TextEncoding.NOT_UTF8),
                Arguments.of("Excel, Unicode Text", withMark(new int[] {0xFF, 0xFE}, rows("\t", ",").getBytes(StandardCharsets.UTF_16LE)), TextEncoding.UTF16),
                Arguments.of("UTF-16, big endian", withMark(new int[] {0xFE, 0xFF}, text.getBytes(StandardCharsets.UTF_16BE)), TextEncoding.UTF16),
                Arguments.of("UTF-16 without its mark", text.getBytes(StandardCharsets.UTF_16LE), TextEncoding.NOT_UTF8));
    }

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

    /** The pages: the file is sent, then the wizard asks for its first lines. It is refused before anything is shown. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("refused")
    void refusedByThePages(String kind, byte[] file, String reason) throws Exception {
        ok(upload("δεδομένα.csv", file));
        assertEquals(List.of("δεδομένα.csv"), stored());

        refused(call(post("/action/getexampledataset")), reason);
        assertEquals(List.of(), stored(), "nothing of the file stays");
        assertEquals("", ok(call(post("/action/getcolumnnames"))), "no dataset is loaded");

        // The user saves the file as UTF-8 and chooses it again: it is loaded, in the same window.
        ok(upload("δεδομένα.csv", rows(";", ",").getBytes(StandardCharsets.UTF_8)));
        JSONArray lines = (JSONArray) new JSONParser().parse(ok(call(post("/action/getexampledataset"))));
        assertEquals(String.join(";", COLUMNS), lines.get(0));
        assertEquals("1;Μαρία0;20;Αθήνα;50,5", lines.get(1));
    }

    /** A script that does not ask for the first lines: the wizard's next call refuses it. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("refused")
    void refusedWithoutTheFirstLines(String kind, byte[] file, String reason) throws Exception {
        ok(upload("data.csv", file));
        refused(call(post("/action/getsmalldataset").param("del", ";").param("datatype", "tabular").param("delset", "")), reason);
        assertEquals(List.of(), stored());
    }

    /** REST. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("refused")
    void refusedByLoadData(String kind, byte[] file, String reason) throws Exception {
        // Also when a dataset was loaded before: a script must not go on with that one.
        ok(load("good.csv", rows(",", ".").getBytes(StandardCharsets.UTF_8), ","));
        refused(load("data.csv", file, ";"), reason);
        assertEquals(List.of("good.csv"), stored());
        assertEquals("", ok(call(post("/action/getcolumnnames"))));
    }

    /** "CSV UTF-8 (Comma delimited)" of Excel on a Greek Windows: the mark of UTF-8, semicolons, decimal commas. */
    @Test
    void utf8OfExcelIsLoaded() throws Exception {
        byte[] file = withMark(new int[] {0xEF, 0xBB, 0xBF}, rows(";", ",").getBytes(StandardCharsets.UTF_8));
        ok(load("ασθενείς 2026.csv", file, ";"));
        JSONObject page = (JSONObject) new JSONParser().parse(ok(call(post("/action/getdataset").param("start", "0").param("length", "3"))));
        JSONObject first = (JSONObject) ((JSONArray) page.get("data")).get(0);
        assertEquals(java.util.Set.copyOf(COLUMNS), first.keySet(), "the names of the columns, the first one without the mark");
        assertEquals("Μαρία0", first.get("όνομα"));
        assertEquals("Αθήνα", first.get("πόλη"));
        assertEquals(50.5, ((Number) first.get("βάρος")).doubleValue(), "a decimal comma is a decimal point");
        assertEquals(40L, page.get("recordsTotal"));
    }

    /** UTF-8 without the mark, from other programs; and a file with letters of ASCII only, whatever its encoding. */
    @Test
    void utf8AndAsciiAreLoaded() throws Exception {
        ok(load("data.csv", rows(",", ".").getBytes(StandardCharsets.UTF_8), ","));
        assertTrue(ok(call(post("/action/getdataset").param("start", "0").param("length", "3"))).contains("Θεσσαλονίκη"));
        ok(mvc.perform(multipart("/loadData").file(new MockMultipartFile("file", "ascii.csv", "text/csv",
                        "id,age\r\n1,20\r\n2,30\r\n3,40\r\n".getBytes(Charset.forName("windows-1253"))))
                .param("datasetType", "tabular").param("del", ",").param("columnsType", "{\"id\":\"int\",\"age\":\"int\"}")
                .session(session)).andReturn().getResponse());
    }

    /** DICOM files are not text either: they keep their own reason. */
    @Test
    void dicomKeepsItsOwnReason() throws Exception {
        byte[] scan = withMark(new int[] {0x00, 0x00, 0xFF, 0xFE, 0x44, 0x49, 0x43, 0x4D, 0xD3, 0x2C}, "x,y\n1,2\n".getBytes(StandardCharsets.US_ASCII));
        MockHttpServletResponse r = load("scan.dcm", scan, ",");
        assertEquals(400, r.getStatus());
        assertEquals("DICOM files are not supported.", message(r));
        // Through the pages too: the first lines are not checked for such a file, the next call refuses it.
        ok(upload("scan.dcm", scan));
        call(post("/action/getexampledataset"));
        r = call(post("/action/getsmalldataset").param("del", ",").param("datatype", "tabular").param("delset", ""));
        assertEquals("DICOM files are not supported.", message(r));
    }

    // ---- calls ---------------------------------------------------------------------------------

    private static void refused(MockHttpServletResponse r, String reason) throws Exception {
        assertEquals(400, r.getStatus(), r.getContentAsString(StandardCharsets.UTF_8));
        JSONObject answer = (JSONObject) new JSONParser().parse(r.getContentAsString(StandardCharsets.UTF_8));
        assertEquals("Fail", answer.get("Status"));
        assertEquals(reason, answer.get("Message"));
        assertEquals(reason, answer.get("error"), "what the pages show");
        assertTrue(reason.contains("CSV UTF-8"), "it says what to do in Excel");
        assertFalse(r.getContentAsString(StandardCharsets.UTF_8).contains("Μαρία"), "no value of the file");
    }

    private static String message(MockHttpServletResponse r) throws Exception {
        return (String) ((JSONObject) new JSONParser().parse(r.getContentAsString(StandardCharsets.UTF_8))).get("Message");
    }

    private MockHttpServletResponse upload(String name, byte[] file) throws Exception {
        return mvc.perform(multipart("/action/upload").file(new MockMultipartFile("file", name, "text/csv", file))
                .param("data", "true").session(session)).andReturn().getResponse();
    }

    private MockHttpServletResponse load(String name, byte[] file, String delimiter) throws Exception {
        return mvc.perform(multipart("/loadData").file(new MockMultipartFile("file", name, "text/csv", file))
                .param("datasetType", "tabular").param("del", delimiter).param("columnsType", TYPES)
                .session(session)).andReturn().getResponse();
    }

    private MockHttpServletResponse call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.session(session)).andReturn().getResponse();
    }

    private static String ok(MockHttpServletResponse r) throws Exception {
        assertEquals(200, r.getStatus(), r.getContentAsString(StandardCharsets.UTF_8));
        return r.getContentAsString(StandardCharsets.UTF_8);
    }

    private File folder() {
        return Path.of(controller.AppCon.storageRoot, session.getId()).toFile();
    }

    /** The files of the session. */
    private List<String> stored() {
        String[] names = folder().list();
        return names == null ? List.of() : Stream.of(names).sorted().toList();
    }
}
