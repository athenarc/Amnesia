package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

/**
 * Disk-based clustering. Its results differ from run to run (it starts from random records), so
 * they cannot be compared with a transcript. The exported file is checked against the input.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "amnesia.security.token=" + ClusteringTest.TOKEN,
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-clustering-tests"
})
@Timeout(value = 120, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ClusteringTest {

    static final String TOKEN = "clustering-test-token-0000000001";
    /** Disk mode renames the column "id" (reserved) to "id_". */
    private static final String HEADER = "id_,age,gender,zip,disease";
    private static final String CHILDREN = "regression/children.csv";
    private static final int ID = 0;
    private static final int AGE = 1;
    private static final int GENDER = 2;
    private static final int ZIP = 3;
    private static final int DISEASE = 4;

    @Autowired
    Environment env;

    @Test
    void everyRecordIsExportedOnceAndUnchangedOutsideTheQuasiIdentifiers() throws Exception {
        checkComplete(run(load(), anonymize("a", "age", "zip"), 1, HEADER).get(0));
    }

    @Test
    void everyCombinationOfQuasiIdentifiersAppearsAtLeastKTimes() throws Exception {
        checkKAnonymous(run(load(), anonymize("a", "age", "zip"), 1, HEADER).get(0), AGE, ZIP);
    }

    /** The working data is in static fields: repeated and successive analyses must not mix. */
    @Test
    void successiveAnalysesInTheSameWindow() throws Exception {
        Scenario s = load();
        s.steps.addAll(anonymize("a", "age", "zip").steps);
        s.steps.addAll(anonymize("b", "age", "zip").steps);
        s.steps.addAll(load().steps);
        List<List<String[]>> results = run(s, anonymize("c", "age", "zip"), 3, HEADER);
        for (List<String[]> rows : results) {
            checkComplete(rows);
            checkKAnonymous(rows, AGE, ZIP);
        }
    }

    /**
     * An age range must contain the age it replaces. Many young children: their ages are small
     * numbers, like the numbers of the range labels.
     */
    @Test
    void ageRangesContainTheOriginalAge() throws Exception {
        Map<String, String[]> original = input(CHILDREN);
        for (int attempt = 0; attempt < 5; attempt++) {
            List<String[]> rows = run(ages(CHILDREN), anonymize("a", "age"), 1, "tag,age,disease").get(0);
            assertEquals(original.size(), rows.size());
            for (String[] row : rows) {
                int age = Integer.parseInt(original.get(row[ID])[AGE]);
                String[] range = row[AGE].split("-");
                assertTrue(age >= Integer.parseInt(range[0]) && age <= Integer.parseInt(range[range.length - 1]),
                        "age " + age + " became " + row[AGE]);
            }
        }
    }
    @Test
    void kLargerThanTheDatasetIsRefused() {
        Scenario s = ages("regression/outliers.csv");
        s.post("refused", "anonymization", "bind", "{\"age\":\"age_hier\"}", "k", "100");
        String answer = transcript(s);
        assertTrue(answer.contains("status: 400\n"), answer);
        assertTrue(answer.contains("k = 100 is larger than the dataset (99 records)"), answer);
    }

    /** 96 records of age 40 and three others: too few for a group of 5, so they are not exported. */
    @Test
    void tooFewOutliersAreSuppressed() {
        List<String[]> rows = run(ages("regression/outliers.csv"), anonymize("a", "age"), 1, "tag,age,disease").get(0);
        assertEquals(96, rows.size());
        assertTrue(rows.stream().allMatch(r -> r[AGE].equals("40")));
    }

    /** The threads share static fields: what an earlier analysis left there must not be needed. */
    @Test
    void theFirstAnalysisAfterTheStart() throws Exception {
        for (String name : List.of("ClusteringRun", "ClusteringRun$Slave", "ClusterBasedAlgorithm")) {
            for (java.lang.reflect.Field f : Class.forName("algorithms.clusterbased." + name).getDeclaredFields()) {
                int m = f.getModifiers();
                assertTrue(!java.lang.reflect.Modifier.isStatic(m) || java.lang.reflect.Modifier.isFinal(m), name + "." + f.getName());
            }
        }
        for (int i = 0; i < 12; i++) {
            assertEquals(96, run(ages("regression/outliers.csv"), anonymize("a", "age"), 1, "tag,age,disease").get(0).size());
        }
    }

    /** Two runs at the same time each use their own data. */
    @Test
    void runsAtTheSameTime() throws Exception {
        Map<String, String[]> original = input(CHILDREN);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            for (int round = 0; round < 6; round++) {
                // The datasets are loaded one after the other; the runs overlap.
                List<RunningWindow> windows = new java.util.ArrayList<>();
                for (int i = 0; i < 4; i++) {
                    windows.add(new RunningWindow(i % 2 == 0));
                }
                List<java.util.concurrent.Future<List<String[]>>> results = new java.util.ArrayList<>();
                for (RunningWindow w : windows) {
                    results.add(pool.submit(w::anonymize));
                }
                for (int i = 0; i < windows.size(); i++) {
                    List<String[]> rows = results.get(i).get();
                    if (!windows.get(i).children) {
                        assertEquals(96, rows.size());
                        assertTrue(rows.stream().allMatch(r -> r[AGE].equals("40")), "ages of another run");
                        continue;
                    }
                    assertEquals(original.size(), rows.size());
                    for (String[] row : rows) {
                        int age = Integer.parseInt(original.get(row[ID])[AGE]);
                        String[] range = row[AGE].split("-");
                        assertTrue(age >= Integer.parseInt(range[0]) && age <= Integer.parseInt(range[range.length - 1]),
                                "age " + age + " became " + row[AGE]);
                        assertEquals(original.get(row[ID])[2], row[2]);
                    }
                    checkGroups(rows, AGE);
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** A window with a dataset, ready to run. */
    private final class RunningWindow {
        final boolean children;
        final java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder().cookieHandler(new java.net.CookieManager()).build();

        RunningWindow(boolean children) throws Exception {
            this.children = children;
            try (InputStream in = getClass().getClassLoader().getResourceAsStream(children ? CHILDREN : "regression/outliers.csv")) {
                String body = "--b\r\nContent-Disposition: form-data; name=\"datasetType\"\r\n\r\nDisk\r\n"
                        + "--b\r\nContent-Disposition: form-data; name=\"del\"\r\n\r\n,\r\n"
                        + "--b\r\nContent-Disposition: form-data; name=\"columnsType\"\r\n\r\n{\"tag\":\"string\",\"age\":\"int\",\"disease\":\"string\"}\r\n"
                        + "--b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"data.csv\"\r\nContent-Type: text/csv\r\n\r\n"
                        + new String(in.readAllBytes(), StandardCharsets.UTF_8) + "\r\n--b--\r\n";
                send("loadData", "multipart/form-data; boundary=b", body);
            }
            send("generateHierarchy", "application/x-www-form-urlencoded", "attribute=age&hierName=h&hierType=range&varType=int"
                    + "&startLimit=0&endLimit=100&step=" + (children ? 1 : 10) + "&fanout=2");
        }

        List<String[]> anonymize() throws Exception {
            return send("anonymization", "application/x-www-form-urlencoded", "bind=" + java.net.URLEncoder.encode("{\"age\":\"h\"}",
                    StandardCharsets.UTF_8) + "&k=5").lines().skip(1).filter(l -> !l.isBlank()).map(l -> l.split(",", -1)).toList();
        }

        private String send(String path, String type, String body) throws Exception {
            java.net.http.HttpResponse<String> r = client.send(java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://127.0.0.1:" + env.getProperty("local.server.port") + "/" + path))
                    .header("X-Amnesia-Token", TOKEN).header("Content-Type", type)
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(body)).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, r.statusCode(), path + " " + r.body());
            return r.body();
        }
    }

    private static void checkGroups(List<String[]> rows, int column) {
        rows.stream().collect(Collectors.groupingBy(r -> r[column], Collectors.counting()))
                .forEach((v, n) -> assertTrue(n >= 5, "only " + n + " records with " + v));
    }

    @Test
    void smallestDatasets() {
        Scenario s = ages("regression/three.csv");
        s.steps.addAll(new Scenario("k").post("export_k2", "anonymization", "bind", "{\"age\":\"age_hier\"}", "k", "2")
                .post("export_k1", "anonymization", "bind", "{\"age\":\"age_hier\"}", "k", "1").steps);
        for (List<String[]> rows : run(s, new Scenario("none"), 2, "tag,age,disease")) {
            assertEquals(3, rows.size());
        }
    }

    /** Few records or a large k: two or three clusters. Each was written over the one before. */
    @Test
    void twoOrThreeClusters() throws Exception {
        for (int n : new int[] {4, 5, 8, 12, 13, 20, 24}) {
            for (int k : new int[] {2, 3, n / 3 + 1}) {
                for (int attempt = 0; attempt < 2; attempt++) {
                    java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder().cookieHandler(new java.net.CookieManager()).build();
                    String text = java.util.stream.IntStream.range(0, n).mapToObj(i -> "T" + i + "," + (i * 4) + ",D")
                            .collect(Collectors.joining("\n", "tag,age,disease\n", "\n"));
                    send(client, "loadData", "multipart/form-data; boundary=b", "--b\r\nContent-Disposition: form-data; name=\"datasetType\"\r\n\r\nDisk\r\n"
                            + "--b\r\nContent-Disposition: form-data; name=\"del\"\r\n\r\n,\r\n"
                            + "--b\r\nContent-Disposition: form-data; name=\"columnsType\"\r\n\r\n{\"tag\":\"string\",\"age\":\"int\",\"disease\":\"string\"}\r\n"
                            + "--b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"data.csv\"\r\nContent-Type: text/csv\r\n\r\n" + text + "\r\n--b--\r\n");
                    send(client, "generateHierarchy", "application/x-www-form-urlencoded",
                            "attribute=age&hierName=h&hierType=range&varType=int&startLimit=0&endLimit=100&step=10&fanout=2");
                    List<String[]> rows = send(client, "anonymization", "application/x-www-form-urlencoded", "bind="
                            + java.net.URLEncoder.encode("{\"age\":\"h\"}", StandardCharsets.UTF_8) + "&k=" + k)
                            .lines().skip(1).filter(l -> !l.isBlank()).map(l -> l.split(",", -1)).toList();
                    String run = n + " records, k = " + k + ": " + rows.stream().map(r -> String.join(",", r)).toList();
                    assertEquals(n, rows.stream().map(r -> r[0]).distinct().count(), run);
                    for (String[] row : rows) {
                        int age = Integer.parseInt(row[0].substring(1)) * 4;
                        String[] range = row[1].split("-");
                        assertTrue(age >= Integer.parseInt(range[0]) && age <= Integer.parseInt(range[range.length - 1]), run);
                    }
                    rows.stream().collect(Collectors.groupingBy(r -> r[1], Collectors.counting()))
                            .forEach((v, count) -> assertTrue(count >= k, run));
                }
            }
        }
    }

    /** A window with a disk dataset: tag, age (int) and pay (double), with a hierarchy for both numbers. */
    private java.net.http.HttpClient numbers(String rows) throws Exception {
        java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder().cookieHandler(new java.net.CookieManager()).build();
        send(client, "loadData", "multipart/form-data; boundary=b", "--b\r\nContent-Disposition: form-data; name=\"datasetType\"\r\n\r\nDisk\r\n"
                + "--b\r\nContent-Disposition: form-data; name=\"del\"\r\n\r\n,\r\n"
                + "--b\r\nContent-Disposition: form-data; name=\"columnsType\"\r\n\r\n{\"tag\":\"string\",\"age\":\"int\",\"pay\":\"double\"}\r\n"
                + "--b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"data.csv\"\r\nContent-Type: text/csv\r\n\r\ntag,age,pay\n"
                + rows + "\r\n--b--\r\n");
        for (String h : List.of("attribute=age&hierName=hage&varType=int", "attribute=pay&hierName=hpay&varType=double")) {
            send(client, "generateHierarchy", "application/x-www-form-urlencoded", h + "&hierType=range&startLimit=0&endLimit=100&step=10&fanout=2");
        }
        return client;
    }

    private List<String[]> cluster(java.net.http.HttpClient client, int k, String... columns) throws Exception {
        return rows(send(client, "anonymization", "application/x-www-form-urlencoded", "bind="
                + java.net.URLEncoder.encode(java.util.Arrays.stream(columns).map(c -> "\"" + c + "\":\"h" + c + "\"").collect(Collectors.joining(",", "{", "}")),
                        StandardCharsets.UTF_8) + "&k=" + k));
    }

    private static List<String[]> rows(String text) {
        return text.lines().skip(1).filter(l -> !l.isBlank()).map(l -> l.split(",", -1)).toList();
    }

    /**
     * When all the numbers of a cluster are missing, they became 2147483646. With one quasi-identifier they are one
     * group, which is exported in another way: so there are two, and half of the values of one are missing.
     */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"age", "pay"})
    void missingNumbers(String column) throws Exception {
        int c = column.equals("age") ? 1 : 2;
        int missing = 0;
        for (int seed = 1; seed <= 12; seed++) {
            java.util.Random r = new java.util.Random(seed);
            Map<String, String> original = new HashMap<>();
            String text = java.util.stream.IntStream.range(0, 125).mapToObj(i -> {
                String number = r.nextInt(2) == 0 ? "" : r.nextInt(99) + (c == 2 ? ".5" : "");
                original.put("T" + i, number);
                return "T" + i + "," + (c == 1 ? number + "," + r.nextInt(99) + ".5" : r.nextInt(99) + "," + number);
            }).collect(Collectors.joining("\n", "", "\n"));
            java.net.http.HttpClient client = numbers(text);
            List<String[]> rows = cluster(client, 5, "age", "pay");
            assertEquals(125, rows.stream().map(x -> x[0]).distinct().count());
            checkKAnonymous(rows, 1, 2);
            for (String[] row : rows) {
                String number = original.get(row[0]);
                String run = "seed " + seed + ", " + row[0] + ": \"" + number + "\" became " + row[c];
                if (row[c].isEmpty()) {
                    assertEquals("", number, run);
                    missing++;
                } else if (number.isEmpty()) {
                    assertTrue(row[c].matches("[\\d.]+-[\\d.]+"), run);
                } else {
                    String[] range = row[c].split("-");
                    double n = Double.parseDouble(number);
                    assertTrue(n >= Double.parseDouble(range[0]) && n <= Double.parseDouble(range[range.length - 1]), run);
                }
            }
            // the page and the information loss know it as a missing value too
            String page = send(client, "action/getanondataset", "application/x-www-form-urlencoded", "start=0&length=125");
            assertTrue(!page.contains("2147483646"), page);
            send(client, "informationLoss", "application/x-www-form-urlencoded", "");
        }
        assertTrue(missing > 20, "the case did not occur");
    }

    /** One large group of equal records, and many small groups: more clusters than were planned. */
    @Test
    void manySmallClusters() throws Exception {
        for (int attempt = 0; attempt < 15; attempt++) {
            String text = java.util.stream.IntStream.range(0, 110).mapToObj(i -> "T" + i + "," + (i < 85 ? 40 : (i - 85) * 4 + 1) + ",1.5")
                    .collect(Collectors.joining("\n", "", "\n"));
            List<String[]> rows = cluster(numbers(text), 20, "age");
            assertEquals(110, rows.size());
            for (String[] row : rows) {
                int i = Integer.parseInt(row[0].substring(1));
                int age = i < 85 ? 40 : (i - 85) * 4 + 1;
                String[] range = row[1].split("-");
                assertTrue(age >= Integer.parseInt(range[0]) && age <= Integer.parseInt(range[range.length - 1]), age + " became " + row[1]);
            }
            rows.stream().collect(Collectors.groupingBy(r -> r[1], Collectors.counting()))
                    .forEach((v, n) -> assertTrue(n >= 20, "only " + n + " records with " + v));
        }
    }

    private String send(java.net.http.HttpClient client, String path, String type, String body) throws Exception {
        java.net.http.HttpResponse<String> r = client.send(java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create("http://127.0.0.1:" + env.getProperty("local.server.port") + "/" + path))
                .header("X-Amnesia-Token", TOKEN).header("Content-Type", type)
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString(body)).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(200, r.statusCode(), path + " " + r.body());
        return r.body();
    }

    /** With more than 16 columns, quasi-identifiers used to be exported unchanged. */
    @Test
    void wideDatasetsOnDisk() {
        checkWide(run(wide("Disk"), new Scenario("k").post("export_a", "anonymization", "bind", WIDE_BIND, "k", "5"),
                1, wideHeader()).get(0));
    }

    @Test
    void wideTabularDatasets() {
        Scenario s = wide("tabular");
        s.post("solutions", "anonymization", "bind", WIDE_BIND, "k", "5");
        java.util.regex.Matcher safe = java.util.regex.Pattern
                .compile("\\{\"result\":\"safe\",\"levels\":\"(\\[\\d+,\\d+])\"").matcher(transcript(s));
        int checked = 0;
        while (safe.find()) {
            Scenario one = wide("tabular");
            one.post("solutions", "anonymization", "bind", WIDE_BIND, "k", "5");
            checkWide(run(one, new Scenario("sol").post("export_a", "getSolution", "sol", safe.group(1)), 1,
                    wideHeader()).get(0));
            checked++;
        }
        assertTrue(checked > 0, "no safe solution");
    }

    private static final String WIDE_BIND = "{\"c2\":\"h2\",\"c17\":\"h17\"}";

    private static Scenario wide(String type) {
        String types = java.util.stream.IntStream.range(0, 22)
                .mapToObj(c -> "\"c" + c + "\":\"" + (c == 2 || c == 17 ? "int" : "string") + "\"")
                .collect(Collectors.joining(",", "{", "}"));
        Scenario s = new Scenario("wide").upload("loadData", "loadData", "file", "regression/wide.csv", "text/csv",
                "datasetType", type, "del", ",", "columnsType", types);
        for (String c : List.of("2", "17")) {
            s.post("hierarchy_" + c, "generateHierarchy", "hierType", "range", "varType", "int", "attribute", "c" + c,
                    "hierName", "h" + c, "startLimit", "0", "endLimit", "100", "step", "10", "fanout", "2");
        }
        return s;
    }

    private static String wideHeader() {
        return java.util.stream.IntStream.range(0, 22).mapToObj(c -> "c" + c).collect(Collectors.joining(","));
    }

    private static void checkWide(List<String[]> rows) {
        assertEquals(300, rows.size());
        checkKAnonymous(rows, 2, 17);
    }

    private static Scenario ages(String dataset) {
        return new Scenario("ages")
                .upload("loadData", "loadData", "file", dataset, "text/csv", "datasetType", "Disk", "del", ",",
                        "columnsType", "{\"tag\":\"string\",\"age\":\"int\",\"disease\":\"string\"}")
                .post("hierarchy_age", "generateHierarchy",
                        "hierType", "range", "varType", "int", "attribute", "age", "hierName", "age_hier",
                        "startLimit", "0", "endLimit", "100", "step", "10", "fanout", "2");
    }

    private static void checkComplete(List<String[]> rows) throws Exception {
        Map<String, String[]> left = input(Scenarios.DATASET);
        for (String[] row : rows) {
            String[] original = left.remove(row[ID]);
            assertTrue(original != null, "unknown or repeated record " + row[ID]);
            assertEquals(original[GENDER], row[GENDER]);
            assertEquals(original[DISEASE], row[DISEASE]);
        }
        assertTrue(left.isEmpty(), left.size() + " records missing");
    }

    private static void checkKAnonymous(List<String[]> rows, int... qis) {
        Map<String, Long> groups = rows.stream().collect(Collectors.groupingBy(
                r -> java.util.Arrays.stream(qis).mapToObj(q -> r[q]).collect(Collectors.joining("|")),
                Collectors.counting()));
        groups.forEach((values, size) -> assertTrue(size >= 5, "only " + size + " records with " + values));
    }

    private static Map<String, String[]> input(String dataset) throws Exception {
        try (InputStream in = ClusteringTest.class.getClassLoader().getResourceAsStream(dataset)) {
            Map<String, String[]> rows = new HashMap<>();
            new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().skip(1).filter(l -> !l.isBlank())
                    .map(l -> l.split(",")).forEach(r -> rows.put(r[ID], r));
            return rows;
        }
    }

    private static Scenario load() {
        return new Scenario("clustering")
                .upload("loadData", "loadData", "file", Scenarios.DATASET, "text/csv",
                        "datasetType", "Disk", "del", ",", "columnsType",
                        "{\"id\":\"string\",\"age\":\"int\",\"gender\":\"string\",\"zip\":\"string\",\"disease\":\"string\"}")
                .post("hierarchy_age", "generateHierarchy",
                        "hierType", "range", "varType", "int", "attribute", "age", "hierName", "age_hier",
                        "startLimit", "0", "endLimit", "100", "step", "10", "fanout", "2")
                .post("hierarchy_zip", "generateHierarchy",
                        "hierType", "mask", "varType", "string", "attribute", "zip",
                        "hierName", "zip_hier", "length", "5");
    }

    private static Scenario anonymize(String name, String... attributes) {
        String bind = java.util.Arrays.stream(attributes).map(a -> "\"" + a + "\":\"" + a + "_hier\"")
                .collect(Collectors.joining(",", "{", "}"));
        return new Scenario("clustering").post("export_" + name, "anonymization", "bind", bind, "k", "5");
    }

    private String transcript(Scenario scenario) {
        String base = "http://127.0.0.1:" + env.getProperty("local.server.port") + "/";
        return new ScenarioRunner(base, TOKEN, List.of()).run(scenario);
    }

    /** Runs the steps and returns the rows of every exported file. */
    private List<List<String[]>> run(Scenario first, Scenario last, int expectedExports, String header) {
        first.steps.addAll(last.steps);
        String transcript = transcript(first);
        List<List<String[]>> exports = java.util.Arrays.stream(transcript.split("\n### "))
                .filter(block -> block.startsWith("export_"))
                .map(block -> {
                    List<String> lines = block.lines().toList();
                    assertEquals("status: 200", lines.get(1), block);
                    assertEquals(header, lines.get(2));
                    return lines.stream().skip(3).filter(l -> !l.isBlank()).map(l -> l.split(",")).toList();
                }).toList();
        assertEquals(expectedExports, exports.size());
        return exports;
    }
}
