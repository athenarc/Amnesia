package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

/** Files of a kind that Amnesia does not load: on every way in, the file is refused and nothing of it stays. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "amnesia.security.token=" + NotSupportedFilesTest.TOKEN,
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-not-supported-tests"
})
class NotSupportedFilesTest {

    static final String TOKEN = "xml-not-supported-token-00000001";
    // The delimiter is in every line, so that it would also load as a table.
    private static final String XML = "<Events>,<MedicalEvent>\n<PatientName>,SECRETNAME\n</MedicalEvent>,</Events>\n";
    private static final String CSV = "name,age\nA,1\nB,2\n";

    @Autowired
    Environment env;

    private HttpClient client;

    @BeforeEach
    void newSession() throws Exception {
        client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        for (Path file : stored()) {
            Files.delete(file);
        }
    }

    @ParameterizedTest
    @CsvSource({"tabular,data.xml", "set,data.xml", "RelSet,data.xml", "Disk,data.xml", "tabular,scan.dcm", "set,scan.dcm",
        "RelSet,scan.dcm", "Disk,scan.dcm", "dicomfile,scan.dcm", "dicomfile,scan.txt"})
    void refusedByLoadData(String type, String name) throws Exception {
        // also when a dataset was loaded before: scripts must not go on with that one
        assertEquals(200, load("tabular", "data.csv", CSV).statusCode());
        refused(load(type, name, XML), name);
        assertEquals("", post("action/getcolumnnames", Map.of()).body());
    }

    @ParameterizedTest
    @ValueSource(strings = {"data.XML", "\u0391\u03c1\u03c7\u03b5\u03af\u03bf.xml", "a.csv.xml", "scan.DCM", "a.csv.dcm"})
    void refusedWhateverTheName(String name) throws Exception {
        refused(load("tabular", name, XML), name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"data.xml", "scan.dcm"})
    void refusedByThePages(String name) throws Exception {
        upload(name);
        assertEquals(1, stored().size());
        refused(post("action/getsmalldataset", Map.of("del", ",", "datatype", "tabular", "delset", ",")), name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"data.xml", "scan.dcm"})
    void refusedByTheTemplateCall(String name) throws Exception {
        refused(send("anonymizedata", "files", name, XML, Map.of("del", ",")), name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"data.xml", "scan.dcm"})
    void refusedByTheOldCall(String name) throws Exception {
        refused(send("dataset", "file", name, XML, Map.of("data", "true", "del", ",", "datatype", "tabular",
                "vartypes", "string,int", "checkColumns", "true,true")), name);
    }

    /** "Delete files" also deletes a refused file. */
    @Test
    void deletedWithTheOtherFiles() throws Exception {
        upload("data.xml");
        assertEquals(200, post("action/deletefiles", Map.of()).statusCode());
        assertEquals(List.of(), stored());
    }

    /** Names that only contain "xml" or "dcm" are tables like any other. */
    @Test
    void otherFilesAreNotRefused() throws Exception {
        assertEquals(200, load("tabular", "xml.csv", CSV).statusCode());
        assertEquals(200, load("tabular", "dcm.csv", CSV).statusCode());
    }

    /** The calls of DICOM do not exist any more. */
    @ParameterizedTest
    @ValueSource(strings = {"loadDICOM", "bindDICOMDataTypes", "action/withoutpatientid", "action/getimagewarning", "action/savetemplate", "action/loadtemplate"})
    void theCallsOfDicom(String call) throws Exception {
        assertEquals(404, post(call, Map.of()).statusCode());
    }

    private void refused(HttpResponse<String> r, String name) throws Exception {
        String message = (name.toLowerCase().endsWith(".xml") ? "XML" : "DICOM") + " files are not supported.";
        assertEquals(400, r.statusCode(), r.body());
        assertTrue(r.body().contains("\"Message\":\"" + message + "\""), r.body());
        assertTrue(r.body().contains("\"error\":\"" + message + "\""), r.body()); // what the pages show
        assertFalse(r.body().contains("SECRETNAME"));
        assertEquals(List.of(), stored().stream().filter(f -> f.getFileName().toString().equals(name)).toList());
        assertTrue(stored().stream().allMatch(f -> f.toString().endsWith(".csv")), stored().toString());
    }

    /** The files of the sessions. */
    private List<Path> stored() throws IOException {
        Path root = Path.of(System.getProperty("java.io.tmpdir"), "amnesia-not-supported-tests", "amnesiaResults");
        if (!Files.exists(root)) {
            return List.of();
        }
        try (Stream<Path> all = Files.walk(root)) {
            return all.filter(Files::isRegularFile).filter(f -> !f.toString().contains("errorLog")).toList();
        }
    }

    private void upload(String name) throws Exception {
        assertEquals(200, send("action/upload", "file", name, XML, Map.of("data", "true")).statusCode());
    }

    private HttpResponse<String> load(String type, String name, String content) throws Exception {
        return send("loadData", "file", name, content, Map.of("datasetType", type, "del", ",", "delSet", "|",
                "columnsType", "{\"name\":\"string\",\"age\":\"int\"}"));
    }

    private HttpResponse<String> send(String call, String field, String name, String content, Map<String, String> fields)
            throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (Map.Entry<String, String> f : fields.entrySet()) {
            body.write(("--B\r\nContent-Disposition: form-data; name=\"" + f.getKey() + "\"\r\n\r\n" + f.getValue() + "\r\n")
                    .getBytes(StandardCharsets.UTF_8));
        }
        body.write(("--B\r\nContent-Disposition: form-data; name=\"" + field + "\"; filename=\"" + name + "\"\r\n\r\n"
                + content + "\r\n--B--\r\n").getBytes(StandardCharsets.UTF_8));
        return client.send(request(call).header("Content-Type", "multipart/form-data; boundary=B")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String call, Map<String, String> fields) throws Exception {
        String form = fields.entrySet().stream().map(e -> e.getKey() + "="
                + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
        return client.send(request(call).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String call) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + env.getProperty("local.server.port") + "/" + call))
                .header("X-Amnesia-Token", TOKEN);
    }
}
