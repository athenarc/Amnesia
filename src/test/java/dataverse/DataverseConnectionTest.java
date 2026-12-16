package dataverse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The Dataverse connector, against a local server. */
class DataverseConnectionTest {

    private HttpServer server;
    private ExecutorService pool;
    private String address;
    private final List<String> requests = new java.util.concurrent.CopyOnWriteArrayList<>();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        pool = Executors.newFixedThreadPool(16);
        server.setExecutor(pool);
        server.createContext("/", e -> {
            String body = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String token = e.getRequestHeaders().getFirst("X-Dataverse-key");
            requests.add(e.getRequestMethod() + " " + e.getRequestURI() + " " + token + " " + e.getRequestHeaders().getFirst("Content-Type") + "\n" + body);
            try {
                Thread.sleep(20); // requests overlap
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
            boolean file = e.getRequestURI().getPath().startsWith("/api/access");
            byte[] answer = (file ? "content for " + token : "{\"data\":[{\"files\":[{\"categories\":[\"Data\"],\"dataFile\":{\"id\":7,"
                    + "\"filename\":\"Πόλη-" + token + ".csv\",\"contentType\":\"text/csv\",\"filesize\":3,\"persistentId\":\"\"}}]}]}").getBytes(StandardCharsets.UTF_8);
            e.sendResponseHeaders("bad".equals(token) ? 401 : 200, answer.length);
            e.getResponseBody().write(answer);
            e.close();
        });
        server.start();
        address = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
        pool.shutdownNow();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://demo.dataverse.org", "HTTP://x", "ftp://x", "demo.dataverse.org", "", " ", "https://", "https:///x", "file:///c:/x",
        "javascript:https://x", "http://x/https://y"})
    void onlyHttps(String server) {
        assertThrows(IllegalArgumentException.class, () -> DataverseConnection.secure(server));
    }

    @Test
    void httpsIsAccepted() {
        assertEquals("https://demo.dataverse.org", DataverseConnection.secure(" https://demo.dataverse.org/ "));
        assertEquals("HTTPS://x:8443/dv", DataverseConnection.secure("HTTPS://x:8443/dv//"));
        assertThrows(IllegalArgumentException.class, () -> DataverseConnection.secure(null));
    }

    /** The calls themselves, with online services turned on. */
    @Test
    void everyCallChecksTheAddress(@TempDir Path dir) throws Exception {
        Path file = Files.writeString(dir.resolve("x.csv"), "a");
        DataverseFile f = new DataverseFile(new JSONObject(Map.of("id", 7L, "filename", "f.csv", "contentType", "text/csv", "filesize", 3L)), new JSONArray());
        new amnesia.config.OnlineServices(true);
        try {
            assertThrows(IllegalArgumentException.class, () -> DataverseConnection.getDataverseFiles(address, "t", "doi:1"));
            assertThrows(IllegalArgumentException.class, () -> DataverseConnection.downloadFile(address, "t", dir.toString(), f));
            assertThrows(IllegalArgumentException.class, () -> DataverseConnection.uploadFile(address, "t", "doi:1", file.toString(), "d"));
        } finally {
            new amnesia.config.OnlineServices(false);
        }
        assertThrows(IllegalStateException.class, () -> DataverseConnection.getDataverseFiles("https://127.0.0.1:1", "t", "doi:1"));
        assertEquals(List.of(), requests);
    }

    @Test
    void theFilesOfADataset() throws Exception {
        List<DataverseFile> files = DataverseConnection.files(address, "t1", "doi:10.5072/FK2/A&x=1");
        assertEquals(1, files.size());
        assertEquals("Πόλη-t1.csv", files.get(0).getFileName());
        assertTrue(requests.get(0).startsWith("GET /api/datasets/:persistentId/versions?persistentId=doi%3A10.5072%2FFK2%2FA%26x%3D1 t1"), requests.get(0));
    }

    @Test
    void anUpload(@TempDir Path dir) throws Exception {
        Path file = Files.writeString(dir.resolve("anonymized_x.csv"), "a,b\n1,Πόλη\n");
        assertTrue(DataverseConnection.upload(address, "t2", "doi:1", file.toString(), "A description"));
        String r = requests.get(0);
        String boundary = r.replaceAll("(?s).*boundary=(\\S+).*", "$1");
        assertTrue(boundary.length() > 20 && !boundary.contains("null"), boundary);
        assertTrue(r.contains("--" + boundary + "\r\n") && r.contains("--" + boundary + "--"), r);
        assertTrue(r.contains("filename=\"anonymized_x.csv\"") && r.contains("a,b\n1,Πόλη\n") && r.contains("A description"), r);
    }

    @Test
    void errors() {
        assertThrows(java.io.IOException.class, () -> DataverseConnection.files(address, "bad", "doi:1"));
    }

    /** The connection was a static field. */
    @Test
    void transfersAtTheSameTime(@TempDir Path dir) throws Exception {
        ExecutorService clients = Executors.newFixedThreadPool(12);
        try {
            List<Future<Boolean>> all = new ArrayList<>();
            for (int i = 0; i < 36; i++) {
                String token = "token" + i;
                int kind = i % 3;
                all.add(clients.submit(() -> {
                    if (kind == 0) {
                        return DataverseConnection.files(address, token, "doi:1").get(0).getFileName().equals("Πόλη-" + token + ".csv");
                    }
                    Path folder = Files.createDirectory(dir.resolve(token));
                    if (kind == 1) {
                        JSONObject f = new JSONObject(Map.of("id", 7L, "filename", "f.csv", "contentType", "text/csv", "filesize", 3L));
                        return DataverseConnection.download(address, token, folder.toString(), new DataverseFile(f, new JSONArray()))
                                && Files.readString(folder.resolve("f.csv")).equals("content for " + token);
                    }
                    Path file = Files.writeString(folder.resolve("u.csv"), "data of " + token + ".");
                    return DataverseConnection.upload(address, token, "doi:1", file.toString(), token)
                            && requests.stream().anyMatch(r -> r.contains(" " + token + " ") && r.contains("data of " + token + "."));
                }));
            }
            for (Future<Boolean> one : all) {
                assertTrue(one.get());
            }
        } finally {
            clients.shutdownNow();
        }
    }
}
