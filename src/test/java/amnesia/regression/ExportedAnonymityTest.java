package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hierarchy.DemographicInfo;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

/**
 * What is exported must really be anonymous: the groups are counted in the exported files, for
 * generated datasets with dates, missing values and sets.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "amnesia.security.token=" + ExportedAnonymityTest.TOKEN,
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-exported-anonymity-tests"
})
@Timeout(value = 300, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ExportedAnonymityTest {

    static final String TOKEN = "exported-anonymity-token-00000001";
    private static final int K = 5;
    private static final List<String> COLUMNS = List.of("tag", "age", "city", "born", "items");
    private static final Map<String, String> TYPES =
            Map.of("tag", "string", "age", "int", "city", "string", "born", "date", "items", "set");

    @Autowired
    Environment env;

    // ---- tables -----------------------------------------------------------------------------

    /** With a date among three quasi-identifiers, "safe" solutions have no group below k. */
    @ParameterizedTest
    @ValueSource(strings = {"pFlash", "Flash"})
    void safeSolutionsWithDates(String algorithm) {
        for (int seed = 1; seed <= 3; seed++) {
            checkSolutions(table(400, seed, 0), algorithm, "age", "city", "born");
            checkSolutions(table(1500, seed, 0.02), algorithm, "age", "city", "born");
            checkSolutions(table(1500, seed, 0.02), algorithm, "city", "born");
        }
    }

    /** Missing numbers are counted as missing, not in the first range. */
    @ParameterizedTest
    @ValueSource(strings = {"pFlash", "Flash"})
    void safeSolutionsWithMissingNumbers(String algorithm) {
        for (int seed = 1; seed <= 3; seed++) {
            checkSolutions(table(300, seed, 0.1), algorithm, "age");
            checkSolutions(table(300, seed, 0.01), algorithm, "age", "city");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"pFlash", "Flash"})
    void safeSolutionsWithMissingDates(String algorithm) {
        for (int seed = 1; seed <= 2; seed++) {
            checkSolutions(table(300, seed, 0.1), algorithm, "born");
            checkSolutions(table(300, seed, 0.01), algorithm, "city", "born");
        }
    }

    /** What is left after suppression must be k-anonymous, missing values included. */
    @Test
    void suppressedSolutionsWithMissingValues() {
        int kept = 0;
        for (List<String> qis : List.of(List.of("age"), List.of("city"), List.of("born"), List.of("age", "city"),
                List.of("city", "born"))) {
            for (int seed = 1; seed <= 2; seed++) {
                List<String> rows = table(150, seed, 0.02);
                Map<String, Boolean> solutions = solutions(rows, "REST", qis);
                Scenario s = anonymizeTable(rows, "REST", qis);
                solutions.forEach((levels, safe) -> {
                    if (!safe) {
                        s.post("percentage " + levels, "getSuppressPercentage", "sol", levels);
                        s.post("export_" + levels, "getSuppressedSolution", "sol", levels);
                    }
                });
                for (Map.Entry<String, Answer> e : exports(s).entrySet()) {
                    assertEquals(200, e.getValue().status(), e.getKey());
                    List<String[]> left = e.getValue().rows();
                    checkKAnonymous(qis + " suppressed " + e.getKey(), left, qis);
                    kept += left.size();
                }
            }
        }
        assertTrue(kept > 0, "everything was suppressed");
    }

    /** The statistics of one attribute call missing values as the exported table does. */
    @Test
    void statisticsOfMissingValues() {
        Scenario s = anonymizeTable(table(300, 1, 0.1), "REST", List.of("age", "city"));
        s.post("statistics", "getStatistics", "sol", "[0,1]", "quasi_ids", "age");
        Answer a = answers(s).get("statistics");
        assertEquals(200, a.status(), a.body());
        assertTrue(a.body().contains("(null)"), a.body());
        assertFalse(a.body().contains("2147483646"), a.body());
    }

    // ---- a table with a set -----------------------------------------------------------------

    /** Every combination of up to m known values must appear in at least k records. */
    @ParameterizedTest
    @CsvSource({"6,2", "2,4", "12,2", "6,3", "12,4"})
    void mixedData(int cities, String fanout) {
        boolean generalized = false;
        for (int seed = 1; seed <= (fanout.equals("2") ? 24 : 12); seed++) {
            for (int m = 2; m <= 3; m++) {
                for (int size : new int[] {60, 200}) {
                    generalized |= checkMixed(size, seed, m, cities, fanout, List.of("age", "city"));
                }
            }
        }
        assertTrue(generalized, "nothing was generalized");
    }

    @ParameterizedTest
    @ValueSource(strings = {"born", "age,born", "city,born", "age,city,born"})
    void mixedDataWithDates(String columns) {
        boolean generalized = false;
        for (int seed = 1; seed <= 12; seed++) {
            for (int m = 2; m <= 3; m++) {
                generalized |= checkMixed(80, seed, m, 6, "2", List.of(columns.split(",")));
            }
        }
        assertTrue(generalized, "nothing was generalized");
    }

    private boolean checkMixed(int size, int seed, int m, int cities, String fanout, List<String> qis) {
        List<String> rows = mixed(size, new Random(seed * 1000L + size), seed % 3 == 0 ? 0.1 : 0, seed % 2 == 0 ? 4 : 1.6,
                cities);
        Scenario s = load("RelSet", rows, fanout, "tag", "age", "city", "born", "items");
        List<String> used = new ArrayList<>(qis);
        used.add("items");
        s.post("export", "anonymization", "bind", bind(used), "k", String.valueOf(K), "m", String.valueOf(m));
        String what = qis + ", seed " + seed + ", m " + m + ", " + size + " records, " + cities + " cities";
        Answer a = exports(s).get("export");
        assertEquals(200, a.status(), what + a.body());
        assertEquals(size, a.rows().size());
        checkKm(what, a.rows(), m, qis);
        return a.rows().stream().anyMatch(r -> qis.stream().anyMatch(q -> r[COLUMNS.indexOf(q)].contains("-")));
    }
    /** A decimal became an integer (12.5 was exported as 12.0, a missing one as 0.0), or the run failed. */
    @ParameterizedTest
    @CsvSource({"1,0", "1,0.1", "0.5,0", "0.5,0.1", "0.1,0", "0.1,0.1"})
    void mixedDataWithCategoriesOfDecimals(double unit, double missing) {
        for (int seed = 1; seed <= 3; seed++) {
            Random r = new Random(seed);
            Map<String, String> originals = new LinkedHashMap<>();
            StringBuilder text = new StringBuilder("tag,pay,items\n");
            for (int i = 0; i < 60; i++) {
                String pay = r.nextDouble() < missing ? "" : String.valueOf(Math.round(r.nextInt(12) * unit * 10) / 10.0);
                originals.put("T" + i, pay);
                text.append("T").append(i).append(',').append(pay).append(",I").append((char) ('A' + r.nextInt(4))).append('\n');
            }
            for (int k : new int[] {1, 6}) {
                Scenario s = new Scenario("decimals").upload("load", "loadData", "file", "inline:" + text, "text/csv", "datasetType",
                        "RelSet", "del", ",", "delSet", "|", "columnsType", "{\"tag\":\"string\",\"pay\":\"double\",\"items\":\"set\"}")
                        .post("pay", "generateHierarchy", "attribute", "pay", "hierName", "hpay", "varType", "double", "hierType",
                                "distinct", "sorting", "alphabetical", "fanout", "3")
                        .post("items", "generateHierarchy", hierarchy("items", "3"))
                        .post("export", "anonymization", "bind", "{\"pay\":\"hpay\",\"items\":\"hitems\"}", "k", String.valueOf(k), "m", "2");
                Map<String, Answer> a = answers(s);
                assertEquals(200, a.get("export").status(), a.get("export").body());
                List<String[]> rows = a.get("export").rows();
                assertEquals(60, rows.size());
                Map<String, String> parents = new HashMap<>();
                Matcher m = Pattern.compile("\"([\\d.]+)\":\\[([^\\]]*)]").matcher(a.get("pay").body());
                while (m.find()) {
                    for (String child : m.group(2).split(",")) {
                        parents.put(child.startsWith("null") ? "" : child, m.group(1));
                    }
                }
                Map<String, Integer> support = new HashMap<>();
                for (String[] row : rows) {
                    String original = originals.get(row[0]);
                    String value = original;
                    while (value != null && !value.equals(row[1])) {
                        value = parents.get(value);
                    }
                    assertEquals(row[1], value, "unit " + unit + ", k " + k + ": \"" + original + "\" became " + row[1]);
                    if (k == 1) {
                        assertEquals(original, row[1]);
                    }
                    count(List.of("pay=" + row[1], row[2]), 2, 0, "", support);
                }
                support.forEach((values, n) -> assertTrue(n >= k, "only " + n + " records with " + values));
            }
        }
    }

    /** The hierarchy of a column with missing decimals could be saved, but not loaded again. */
    @ParameterizedTest
    @ValueSource(strings = {"tabular", "RelSet", "Disk"})
    void aSavedHierarchyWithMissingDecimals(String type) {
        String items = type.equals("RelSet") ? ",items" : "";
        String text = "tag,pay" + items + "\n" + IntStream.range(0, 40).mapToObj(i -> "T" + i + "," + (i % 8 == 0 ? "" : i % 8 + 0.5)
                + (items.isEmpty() ? "" : ",I" + i % 2)).collect(Collectors.joining("\n")) + "\n";
        Scenario load = new Scenario("data").upload("load", "loadData", "file", "inline:" + text, "text/csv", "datasetType", type,
                "del", ",", "delSet", "|", "columnsType", "{\"tag\":\"string\",\"pay\":\"double\"" + (items.isEmpty() ? "" : ",\"items\":\"set\"") + "}");
        Scenario save = new Scenario("save");
        save.steps.addAll(load.steps);
        save.post("pay", "generateHierarchy", "attribute", "pay", "hierName", "hpay", "varType", "double", "hierType", "distinct",
                "sorting", "alphabetical", "fanout", "3").post("select", "action/saveselectedhier", "hiername", "hpay").get("file", "action/savehierarchy");
        String file = answers(save).get("file").body();
        assertTrue(type.equals("Disk") || file.contains("null"), file); // on disk it is a number
        Map<String, List<String>> results = new HashMap<>();
        for (boolean saved : new boolean[] {false, true}) {
            Scenario s = new Scenario("use");
            s.steps.addAll(load.steps);
            if (saved) {
                s.upload("hierarchy", "loadHierarchies", "hierarchies", "inline:hpay.json:" + file, "application/json")
                        .post("select", "action/saveselectedhier", "hiername", "hpay").get("again", "action/savehierarchy");
            } else {
                s.steps.add(save.steps.get(1));
            }
            if (!items.isEmpty()) {
                s.post("items", "generateHierarchy", hierarchy("items", "3"));
            }
            s.post("export", "anonymization", "bind", "{\"pay\":\"hpay\"" + (items.isEmpty() ? "" : ",\"items\":\"hitems\"") + "}", "k", "5", "m", "2");
            if (type.equals("tabular")) {
                s.post("export", "getSolution", "sol", "[1]");
            }
            Map<String, Answer> a = answers(s);
            assertEquals(200, a.get("export").status(), (saved ? a.get("hierarchy").body() : "") + a.get("export").body());
            if (saved) {
                assertEquals(file, a.get("again").body());
            }
            assertEquals(40, a.get("export").rows().size());
            results.put(String.valueOf(saved), a.get("export").rows().stream().map(r -> String.join(",", r)).sorted().toList());
        }
        if (!type.equals("Disk")) { // starts from random records
            assertEquals(results.get("false"), results.get("true"));
        }
    }

    // ---- demographic ------------------------------------------------------------------------

    /** Zip codes are generalized as far as the population requires. */
    @Test
    void demographicZipCodes() {
        Map<String, Integer> population = new HashMap<>();
        IntStream.range(1000, 2000).forEach(zip -> population.put(String.valueOf(zip), 1 + zip % 7));
        int k = 300;
        List<String> rows = IntStream.range(0, 60).mapToObj(i -> "T" + i + "," + (1000 + i * 13)).toList();
        Map<String, Map<String, String>> results = new HashMap<>();
        for (String type : List.of("tabular", "Disk")) {
            DemographicInfo.countryDistributionZip = new HashMap<>(Map.of("Testland", new HashMap<>(population)));
            Map<String, String> result = demographic(type, "tag,zip", rows, "zip", "string", "ZipCode", "Testland", k);
            result.forEach((tag, zip) -> {
                Pattern covered = Pattern.compile(zip.replace("*", "."));
                assertTrue(covered.matcher(original(rows, tag)).matches(), tag + " became " + zip);
                int people = population.entrySet().stream().filter(e -> covered.matcher(e.getKey()).matches())
                        .mapToInt(Map.Entry::getValue).sum();
                assertTrue(people >= k, type + ": " + zip + " covers " + people + " people");
            });
            results.put(type, result);
        }
        assertEquals(results.get("tabular"), results.get("Disk"));
    }

    /** Ages failed as soon as one had to be generalized, and always on disk. */
    @Test
    void demographicAges() {
        List<String> rows = IntStream.range(0, 90).mapToObj(i -> "T" + i + "," + i).toList();
        boolean some = false;
        for (int k : new int[] {5, 15000, 20000, 25000, 30000, 500000}) {
            Map<String, Map<String, String>> results = new HashMap<>();
            for (String type : List.of("tabular", "Disk")) {
                Map<String, String> result = demographic(type, "tag,age", rows, "age", "int", "Age", "Slovenia", k);
                assertEquals(90, result.size());
                result.forEach((tag, value) -> {
                    String[] range = value.split("-");
                    int age = Integer.parseInt(original(rows, tag));
                    assertTrue(age >= Double.parseDouble(range[0]) && age <= Double.parseDouble(range[range.length - 1]),
                            type + ", k " + k + ": age " + age + " became " + value);
                });
                long ranges = result.values().stream().filter(v -> v.contains("-")).count();
                some |= ranges > 0 && ranges < 90;
                assertTrue(k != 500000 || ranges == 90, type + ": " + ranges + " ages were generalized");
                results.put(type, result);
            }
            assertEquals(results.get("tabular"), results.get("Disk"), "k " + k);
        }
        assertTrue(some, "no k generalizes only some of the ages");
    }
    /** k counts inhabitants here, not records: it may be larger than the dataset. */
    private Map<String, String> demographic(String type, String header, List<String> rows, String column,
                                            String columnType, String attribute, String country, int k) {
        String text = header + "\n" + String.join("\n", rows) + "\n";
        Scenario s = new Scenario("demographic")
                .upload("load", "loadData", "file", "inline:" + text, "text/csv", "datasetType", type, "del", ",",
                        "columnsType", "{\"tag\":\"string\",\"" + column + "\":\"" + columnType + "\"}")
                .post("hierarchy", "generateAndLoadDemographicHierarchy", "hier_attr", attribute, "country", country,
                        "varType", columnType);
        String name = "demographic_" + (attribute.equals("Age") ? "age_" : "zipcode_") + country;
        Answer hierarchy = answers(s).get("hierarchy");
        Matcher m = Pattern.compile("\"hierName\":\"([^\"]+)\"").matcher(hierarchy.body());
        if (m.find()) {
            name = m.group(1);
        }
        if (attribute.equals("ZipCode") && DemographicInfo.countryDistributionZip == null) {
            throw new IllegalStateException("the test distribution is gone");
        }
        s.post("export", "anonymization", "bind", "{\"" + column + "\":\"" + name + "\"}", "k", String.valueOf(k));
        Answer a = exports(s).get("export");
        assertEquals(200, a.status(), hierarchy.body() + a.body());
        return a.rows().stream().collect(Collectors.toMap(r -> r[0], r -> r[1]));
    }

    private static String original(List<String> rows, String tag) {
        return rows.stream().filter(r -> r.startsWith(tag + ",")).findFirst().orElseThrow().split(",")[1];
    }

    // ---- k larger than the dataset ----------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"tabular", "Disk", "RelSet", "set"})
    void kLargerThanTheDatasetIsRefusedByTheRestApi(String type) {
        for (int k : new int[] {20, 21}) {
            Scenario s = small(type);
            String bind = bind(type.equals("set") ? List.of("items") : type.equals("RelSet")
                    ? List.of("age", "items") : List.of("age"));
            s.post("export", "anonymization", "bind", bind, "k", String.valueOf(k), "m", "2");
            Answer a = exports(s).get("export");
            if (k == 20) {
                assertEquals(200, a.status(), a.body());
            } else {
                checkRefused(a, 400);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"tabular/pFlash", "tabular/Flash", "Disk/clustering", "RelSet/mixedapriori", "set/apriori"})
    void kLargerThanTheDatasetIsRefusedInThePages(String typeAndAlgorithm) {
        String[] x = typeAndAlgorithm.split("/");
        String relations = x[0].equals("set") ? "hitems" : x[0].equals("RelSet") ? ",hage,,,hitems" : ",hage,";
        Scenario s = small(x[0]);
        s.post("export", "action/algorithmexecution", "k", "21", "m", "2", "algo", x[1], "relations", relations);
        checkRefused(exports(s).get("export"), 200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"tabular/pFlash", "tabular/Flash", "set/apriori"})
    void kLargerThanTheDatasetIsRefusedByAnonymize(String typeAndAlgorithm) {
        String[] x = typeAndAlgorithm.split("/");
        Scenario s = small(x[0]);
        s.post("export", "anonymize", "k", "21", "m", "2", "algo", x[1], "relations",
                x[0].equals("set") ? "hitems" : ",hage,");
        checkRefused(exports(s).get("export"), 200);
    }

    /** The template call has the data, the template and the hierarchies in one request. */
    @Test
    void kLargerThanTheDatasetIsRefusedByTheTemplateCall() throws Exception {
        assertTrue(template(20).startsWith("200 tag,age,city"), template(20));
        assertEquals("400 k = 21 is larger than the dataset (20 records). Choose a smaller k.", template(21));
    }

    private String template(int k) throws Exception {
        Scenario s = small("tabular");
        String rows = s.steps.get(0).fileResource().substring("inline:".length());
        s.post("select", "action/saveselectedhier", "hiername", "hage").get("hierarchy", "action/savehierarchy");
        String text = "// check columns, vartypes //\ntag: true,string\nage: true,int,hage\ncity: true,string\n// END //\n"
                + "// set k //\n\nk:" + k + "\n";
        StringBuilder body = new StringBuilder("--b\r\nContent-Disposition: form-data; name=\"del\"\r\n\r\n,\r\n");
        Map<String, String> files = new LinkedHashMap<>();
        files.put("data.csv", rows);
        files.put("template.txt", text);
        files.put("hage.json", answers(s).get("hierarchy").body());
        files.forEach((name, content) -> body.append("--b\r\nContent-Disposition: form-data; name=\"files\"; filename=\"")
                .append(name).append("\"\r\n\r\n").append(content).append("\r\n"));
        HttpResponse<String> r = HttpClient.newHttpClient().send(HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + env.getProperty("local.server.port") + "/anonymizedata"))
                .header("X-Amnesia-Token", TOKEN).header("Content-Type", "multipart/form-data; boundary=b")
                .POST(HttpRequest.BodyPublishers.ofString(body + "--b--\r\n")).build(), HttpResponse.BodyHandlers.ofString());
        return r.statusCode() + " " + r.body().trim();
    }

    /** A refused run changes nothing: the earlier result is still the one that is exported. */
    @Test
    void aRefusedRunKeepsTheEarlierResult() {
        Scenario s = small("tabular");
        s.post("anonymization", "anonymization", "bind", bind(List.of("age")), "k", "4");
        s.post("refused", "anonymization", "bind", bind(List.of("city")), "k", "21");
        s.post("export", "getSolution", "sol", "[4]");
        List<String[]> rows = exports(s).get("export").rows();
        assertTrue(rows.stream().allMatch(r -> r[1].contains("-")), "age was not generalized");
        assertTrue(rows.stream().allMatch(r -> r[2].startsWith("City") && r[2].length() == 5), "city was generalized");
    }

    // ---- demographic hierarchies are not combined with others --------------------------

    private static final String[] AGE_RANGE = {"typehier", "range", "vartype", "int", "onattribute", "1", "step", "10",
        "sorting", "alphabetical", "hiername", "hage2", "fanout", "2", "limits", "0-100", "months", "0", "days", "0",
        "years", "0", "length", "0"};
    private static final String[] AGE_DEMOGRAPHIC = {"hier_attr", "Age", "country", "Slovenia", "varType", "int"};

    @ParameterizedTest
    @ValueSource(strings = {"tabular", "Disk"})
    void otherHierarchiesAreRefusedAfterADemographicOne(String type) {
        Scenario s = small(type);
        Scenario load = new Scenario("load");
        load.steps.add(s.steps.get(0));
        Scenario saved = small(type);
        saved.post("select", "action/saveselectedhier", "hiername", "hage").get("file", "action/savehierarchy");
        String file = answers(saved).get("file").body();

        load.post("demographic", "generateAndLoadDemographicHierarchy", AGE_DEMOGRAPHIC)
                .post("kind", "action/gethierarchykind")
                .post("rest", "generateHierarchy", hierarchy("age", "2"))
                .post("page", "action/autogeneratehierarchy", AGE_RANGE)
                .upload("rest_file", "loadHierarchies", "hierarchies", "inline:hage.json:" + file, "application/json")
                .upload("upload", "action/upload", "file", "inline:hage.json:" + file, "application/json", "data", "false")
                .post("page_file", "action/loadhierarchy", "filename", "hage.json")
                .post("export", "anonymization", "bind", "{\"age\":\"hage\"}", "k", "5");
        Map<String, Answer> a = answers(load);
        assertEquals(200, a.get("demographic").status(), a.get("demographic").body());
        assertEquals("demographic", a.get("kind").body());
        assertEquals(400, a.get("rest").status(), a.get("rest").body());
        assertTrue(a.get("page").body().startsWith("refused:"), a.get("page").body());
        assertTrue(a.get("rest_file").status() >= 400, a.get("rest_file").body());
        assertTrue(a.get("rest_file").body().contains("demographic"), a.get("rest_file").body());
        assertTrue(a.get("page_file").body().startsWith("refused:"), a.get("page_file").body());
        assertTrue(a.get("export").status() >= 400, a.get("export").body());
    }

    @Test
    void demographicHierarchiesAreRefusedAfterOthers() {
        Scenario s = small("tabular");
        s.post("kind", "action/gethierarchykind")
                .post("rest", "generateAndLoadDemographicHierarchy", AGE_DEMOGRAPHIC)
                .post("page", "action/generatedemographichierarchy", "hier", "age", "country", "Slovenia", "nodeType", "int")
                .post("hierarchies", "action/gethierarchies", "selectedhier", "null");
        Map<String, Answer> a = answers(s);
        assertEquals("other", a.get("kind").body());
        assertTrue(a.get("rest").status() >= 400, a.get("rest").body());
        assertTrue(a.get("page").body().startsWith("refused:"), a.get("page").body());
        assertFalse(a.get("hierarchies").body().contains("demographic"), a.get("hierarchies").body());
    }

    /** The population is not in the file, so a saved demographic hierarchy is not one any more. */
    @Test
    void demographicHierarchiesAreNotLoadedFromAFile() {
        Scenario s = small("tabular");
        s.post("select", "action/saveselectedhier", "hiername", "hage").get("file", "action/savehierarchy");
        String file = answers(s).get("file").body().replace("\"hierType\":\"range\"", "\"hierType\":\"range_demographic\"");
        assertTrue(file.contains("range_demographic"), file);
        Scenario load = new Scenario("load");
        load.steps.add(s.steps.get(0));
        load.upload("rest", "loadHierarchies", "hierarchies", "inline:hage.json:" + file, "application/json")
                .upload("upload", "action/upload", "file", "inline:hage.json:" + file, "application/json", "data", "false")
                .post("page", "action/loadhierarchy", "filename", "hage.json")
                .post("kind", "action/gethierarchykind");
        Map<String, Answer> a = answers(load);
        assertEquals(400, a.get("rest").status(), a.get("rest").body());
        assertTrue(a.get("page").body().startsWith("refused:"), a.get("page").body());
        assertEquals("none", a.get("kind").body());
    }

    /** After they are removed, the others can be used, with the method for them. */
    @Test
    void otherHierarchiesAfterTheDemographicOnesAreRemoved() {
        Scenario s = smallWithDemographicAge("tabular");
        s.steps.add(2, new Scenario("r").post("remove", "removeHierarchy", "hierName", "demographic_age_Slovenia")
                .steps.get(0));
        s.post("export", "anonymization", "bind", bind(List.of("age")), "k", "5");
        Map<String, Answer> a = answers(s);
        assertEquals(200, a.get("demographic").status(), a.get("demographic").body());
        assertEquals(200, a.get("remove").status(), a.get("remove").body());
        assertEquals(200, a.get("export").status(), a.get("export").body());
        assertTrue(a.get("export").body().contains("Solutions"), a.get("export").body());
    }

    /** The method must fit the hierarchies, whatever a call asks for. */
    @ParameterizedTest
    @ValueSource(strings = {"tabular", "Disk"})
    void theMethodMustFitTheHierarchies(String type) {
        Scenario other = small(type);
        other.post("export", "action/algorithmexecution", "k", "5", "m", "0", "algo", "demographic", "relations", ",hage,");
        Answer a = exports(other).get("export");
        assertTrue(a.body().startsWith("refused:"), a.body());

        Scenario demographic = new Scenario("d");
        demographic.steps.add(other.steps.get(0));
        demographic.post("demographic", "generateAndLoadDemographicHierarchy", AGE_DEMOGRAPHIC);
        for (String algorithm : List.of("pFlash", "Flash", "clustering")) {
            demographic.post("export_" + algorithm, "action/algorithmexecution", "k", "5", "m", "0", "algo", algorithm,
                    "relations", ",demographic_age_Slovenia,");
        }
        demographic.post("export_anonymize", "anonymize", "k", "5", "m", "0", "algo", "pFlash", "relations",
                ",demographic_age_Slovenia,");
        exports(demographic).forEach((name, x) -> assertTrue(x.body().startsWith("refused:"), name + x.body()));
    }

    // ---- imported rules, and errors ----------------------------------------------------

    /** With imported rules, the exported "anonymized" table was the original one. */
    @ParameterizedTest
    @ValueSource(strings = {"tabular", "Disk"})
    void importedRulesAreUsedInTheExport(String type) {
        Scenario s = small("tabular");
        s.post("anonymization", "anonymization", "bind", bind(List.of("age")), "k", "4")
                .post("rules", "getAnonRules", "sol", "[2]");
        String rules = answers(s).get("rules").body() + "\n";
        Scenario use = small(type);
        use.steps.subList(1, use.steps.size()).clear();
        use.upload("export_rest", "loadAnonRules", "rules", "inline:rules.txt:" + rules, "text/plain");
        use.upload("upload", "action/upload", "file", "inline:rules.txt:" + rules, "text/plain", "data", "false")
                .post("import", "action/loadanonymizationrules", "filename", "rules.txt");
        use.post("page", "action/getanondataset", "start", "0", "length", "5").get("export_page", "action/saveanonymizedataset");
        exports(use).forEach((name, a) -> {
            assertEquals(200, a.status(), name + a.body());
            assertEquals(20, a.rows().size());
            a.rows().forEach(r -> assertTrue(r[1].contains("-"), name + ": age " + r[1]));
        });
        assertEquals(2, exports(use).size());
    }

    /** A value without a rule is replaced by stars (ImportedRulesTest), never an original value in the export. */
    @Test
    void valuesWithoutARule() {
        Scenario s = small("tabular");
        s.post("anonymization", "anonymization", "bind", bind(List.of("age")), "k", "4")
                .post("rules", "getAnonRules", "sol", "[2]");
        String rules = answers(s).get("rules").body() + "\n";
        Scenario use = new Scenario("use").upload("load", "loadData", "file", "inline:tag,age,city\nT1,5,CityA\nT2,77,CityB\n",
                "text/csv", "datasetType", "tabular", "del", ",", "columnsType", "{\"tag\":\"string\",\"age\":\"int\",\"city\":\"string\"}");
        use.upload("export_rest", "loadAnonRules", "rules", "inline:rules.txt:" + rules, "text/plain");
        Answer a = exports(use).get("export_rest");
        assertEquals(200, a.status(), a.body());
        a.rows().forEach(r -> assertEquals(r[0].equals("T2"), r[1].equals("*****"), String.join(",", r)));
    }

    /** On request, values that a spreadsheet would run as formulas are text. Otherwise nothing changes. */
    @ParameterizedTest
    @ValueSource(strings = {"tabular", "Disk", "RelSet", "set"})
    void formulasInTheExport(String type) {
        boolean mixed = type.equals("RelSet");
        String text = type.equals("set") ? "items\n" + "=1+1|a\n".repeat(20) : "tag,age,note" + (mixed ? ",items" : "") + "\n"
                + IntStream.range(0, 20).mapToObj(i -> "T" + i + "," + i * 5 + ",=1+" + i + (mixed ? ",=a" : "")).collect(Collectors.joining("\n")) + "\n";
        for (boolean asked : new boolean[] {false, true}) {
            Scenario s = new Scenario("formulas").upload("load", "loadData", "file", "inline:" + text, "text/csv", "datasetType", type,
                    "del", type.equals("set") ? "|" : ",", "delSet", "|", "columnsType", type.equals("set") ? "{\"items\":\"set\"}"
                    : "{\"tag\":\"string\",\"age\":\"int\",\"note\":\"string\"" + (mixed ? ",\"items\":\"set\"" : "") + "}");
            if (!type.equals("set")) {
                s.post("age", "generateHierarchy", hierarchy("age", "2"));
            }
            if (mixed || type.equals("set")) {
                s.post("items", "generateHierarchy", hierarchy("items", "3"));
            }
            List<String> bind = type.equals("set") ? List.of("items") : mixed ? List.of("age", "items") : List.of("age");
            s.post("export", "anonymization", "bind", bind(bind), "k", "2", "m", "2", "spreadsheet", String.valueOf(asked));
            if (type.equals("tabular")) {
                s.post("export", "getSolution", "sol", "[2]", "spreadsheet", String.valueOf(asked));
            }
            Answer a = exports(s).get("export");
            assertEquals(200, a.status(), a.body());
            assertEquals(20, a.rows().size());
            for (String[] row : a.rows()) {
                String value = row[type.equals("set") ? 0 : 2];
                if (type.equals("set")) {
                    value = java.util.Arrays.stream(row).filter(v -> v.contains("=")).findFirst().orElse(value);
                    assertEquals(asked && value.startsWith("'=") || !asked && !value.startsWith("'") || value.startsWith("a"), true, value);
                } else {
                    assertEquals(asked, value.startsWith("'=1+"), value);
                    assertEquals(!asked, value.startsWith("=1+"), value);
                }
            }
        }
    }

    /** A solution that does not exist was answered with the original table. */
    @ParameterizedTest
    @ValueSource(strings = {"[9]", "[2,2]", "[x]"})
    void solutionsThatDoNotExist(String solution) {
        Scenario s = small("tabular");
        s.post("anonymization", "anonymization", "bind", bind(List.of("age", "city")), "k", "4")
                .post("export", "getSolution", "sol", solution.equals("[2,2]") ? "[9,9]" : solution);
        Answer a = exports(s).get("export");
        assertTrue(a.status() >= 400, a.body());
    }

    /** A new run replaces the rules imported before. */
    @ParameterizedTest
    @ValueSource(strings = {"REST", "pages", "anonymize"})
    void aRunAfterImportedRules(String call) {
        Scenario s = small("tabular");
        s.post("anonymization", "anonymization", "bind", bind(List.of("age")), "k", "4")
                .post("rules", "getAnonRules", "sol", "[2]");
        String rules = answers(s).get("rules").body() + "\n";
        Scenario use = small("tabular");
        use.upload("rules", "loadAnonRules", "rules", "inline:rules.txt:" + rules, "text/plain");
        if (call.equals("REST")) {
            use.post("run", "anonymization", "bind", bind(List.of("city")), "k", "4");
        } else {
            use.post("run", call.equals("pages") ? "action/algorithmexecution" : "anonymize", "k", "4", "m", "0",
                    "algo", "pFlash", "relations", ",,hcity");
        }
        use.post("export", "getSolution", "sol", "[1]");
        Answer a = exports(use).get("export");
        assertEquals(200, a.status(), a.body());
        a.rows().forEach(r -> assertTrue(!r[1].contains("-") && !r[2].startsWith("City"), String.join(",", r)));
    }

    /** An error during the run must not end as "ok" with the solutions found until then. */
    @Test
    void anonymizeReportsErrors() {
        // This method does not work on sets.
        Scenario s = small("RelSet");
        s.post("export", "anonymize", "k", "5", "m", "0", "algo", "pFlash", "relations",
                ",,,,hitems");
        Answer a = exports(s).get("export");
        assertEquals("wrong", a.body(), "status " + a.status());
    }

    private static void checkRefused(Answer a, int status) {
        assertEquals(status, a.status(), a.body());
        assertTrue(a.body().contains("k = 21 is larger than the dataset (20 records)"), a.body());
        assertEquals(status == 200, a.body().startsWith("refused:"), a.body());
    }

    /** The demographic hierarchy first: it is not accepted after the others. */
    private static Scenario smallWithDemographicAge(String type) {
        Scenario s = small(type);
        s.steps.addAll(1, new Scenario("d").post("demographic", "generateAndLoadDemographicHierarchy",
                "hier_attr", "Age", "country", "Slovenia", "varType", "int").steps);
        return s;
    }

    private static Scenario small(String type) {
        if (type.equals("set")) {
            String text = "items\n" + IntStream.range(0, 20).mapToObj(i -> "I" + (char) ('A' + i % 5) + "|I"
                    + (char) ('F' + i % 3)).collect(Collectors.joining("\n")) + "\n";
            return new Scenario("set")
                    .upload("load", "loadData", "file", "inline:" + text, "text/csv", "datasetType", "set", "del", "|",
                            "columnsType", "{\"items\":\"set\"}")
                    .post("hierarchy_items", "generateHierarchy", hierarchy("items", "3"));
        }
        if (type.equals("RelSet")) {
            return load("RelSet", mixed(20, new Random(1), 0, 1.6, 6), "2", "tag", "age", "city", "born", "items");
        }
        List<String> rows = IntStream.range(0, 20).mapToObj(i -> "T" + i + "," + i * 5 + ",City"
                + (char) ('A' + i % 4)).toList();
        return load(type, rows, "3", "tag", "age", "city");
    }

    // ---- data and calls ---------------------------------------------------------------------

    private static List<String> table(int size, int seed, double missing) {
        Random r = new Random(seed * 100L + size);
        UnaryOperator<String> maybe = v -> missing > 0 && r.nextDouble() < missing ? "" : v;
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            rows.add("T" + i + "," + maybe.apply(String.valueOf(r.nextInt(100))) + ","
                    + maybe.apply("City" + (char) ('A' + r.nextInt(12))) + ","
                    + maybe.apply(String.format("%02d/%02d/%d", 1 + r.nextInt(28), 1 + r.nextInt(12),
                            1951 + r.nextInt(55))));
        }
        return rows;
    }

    private static List<String> mixed(int size, Random r, double missing, double skew, int cities) {
        Random dates = new Random(size);
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            TreeSet<String> items = new TreeSet<>();
            for (int n = 1 + r.nextInt(4); n > 0; n--) {
                items.add("I" + (char) ('A' + (int) (10 * Math.pow(r.nextDouble(), skew))));
            }
            rows.add("T" + i + "," + (r.nextDouble() < missing ? "" : r.nextInt(100)) + ",City"
                    + (char) ('A' + r.nextInt(cities)) + ","
                    + String.format("%02d/%02d/%d", 1 + dates.nextInt(28), 1 + dates.nextInt(12), 1951 + dates.nextInt(55)) + ","
                    + String.join("|", items));
        }
        return rows;
    }
    private static String[] hierarchy(String column, String fanout) {
        List<String> fields = new ArrayList<>(List.of("attribute", column, "hierName", "h" + column, "varType",
                column.equals("items") ? "string" : TYPES.get(column)));
        fields.addAll(switch (column) {
            case "age" -> List.of("hierType", "range", "startLimit", "0", "endLimit", "100", "step", "10", "fanout", "2");
            case "born" -> List.of("hierType", "range", "startYear", "1950", "endYear", "2010", "years", "5", "months",
                    "0", "days", "0", "fanout", "3");
            case "city" -> List.of("hierType", "distinct", "sorting", "alphabetical", "fanout", fanout);
            default -> List.of("hierType", "distinct", "sorting", "alphabetical", "fanout", "3");
        });
        return fields.toArray(String[]::new);
    }

    private static Scenario load(String type, List<String> rows, String fanout, String... columns) {
        String types = Arrays.stream(columns).map(c -> "\"" + c + "\":\"" + TYPES.get(c) + "\"")
                .collect(Collectors.joining(",", "{", "}"));
        String text = String.join(",", columns) + "\n" + String.join("\n", rows) + "\n";
        Scenario s = new Scenario("data").upload("load", "loadData", "file", "inline:" + text, "text/csv",
                "datasetType", type, "del", ",", "delSet", "|", "columnsType", types);
        for (String c : columns) {
            if (!c.equals("tag")) {
                s.post("hierarchy_" + c, "generateHierarchy", hierarchy(c, c.equals("city") ? fanout : "3"));
            }
        }
        return s;
    }

    private static String bind(Collection<String> qis) {
        return qis.stream().map(q -> "\"" + q + "\":\"h" + q + "\"").collect(Collectors.joining(",", "{", "}"));
    }

    private static Scenario anonymizeTable(List<String> rows, String algorithm, List<String> qis) {
        Scenario s = load("tabular", rows, "3", "tag", "age", "city", "born");
        if (algorithm.equals("REST")) {
            return s.post("run", "anonymization", "bind", bind(qis), "k", String.valueOf(K));
        }
        String relations = COLUMNS.subList(0, 4).stream().map(c -> qis.contains(c) ? "h" + c : "")
                .collect(Collectors.joining(","));
        return s.post("run", "action/algorithmexecution", "k", String.valueOf(K), "m", "0", "algo", algorithm,
                "relations", relations).get("graph", "action/getsolutiongraph");
    }

    /** The solutions, and whether Amnesia calls them safe. */
    private Map<String, Boolean> solutions(List<String> rows, String algorithm, List<String> qis) {
        Map<String, Answer> answers = answers(anonymizeTable(rows, algorithm, qis));
        Map<String, Boolean> solutions = new LinkedHashMap<>();
        String text = answers.get(algorithm.equals("REST") ? "run" : "graph").body();
        for (String one : text.split("\\{")) {
            Matcher levels = Pattern.compile("\"(?:levels|label)\":\"(\\[[\\d, ]+])\"").matcher(one);
            if (levels.find()) {
                solutions.put(levels.group(1).replace(" ", ""), !one.contains("unsafe") && !one.contains("\"red\""));
            }
        }
        assertFalse(solutions.isEmpty(), text);
        return solutions;
    }

    /** Every solution is exported: "safe" must be k-anonymous, and "unsafe" must not be. */
    private void checkSolutions(List<String> rows, String algorithm, String... columns) {
        List<String> qis = List.of(columns);
        Map<String, Boolean> solutions = solutions(rows, algorithm, qis);
        assertTrue(solutions.containsValue(true), "no safe solution");
        Scenario s = anonymizeTable(rows, algorithm, qis);
        solutions.keySet().forEach(levels -> s.post("export_" + levels, "getSolution", "sol", levels));
        exports(s).forEach((name, a) -> {
            String what = algorithm + " " + qis + " " + rows.size() + " records, " + name;
            assertEquals(200, a.status(), a.body());
            assertEquals(rows.size(), a.rows().size());
            if (solutions.get(name.substring("export_".length()))) {
                checkKAnonymous(what, a.rows(), qis);
            } else {
                assertTrue(groups(a.rows(), qis).values().stream().anyMatch(n -> n < K), what + " is called unsafe");
            }
        });
    }

    private static Map<String, Long> groups(List<String[]> rows, List<String> qis) {
        return rows.stream().collect(Collectors.groupingBy(
                r -> qis.stream().map(q -> r[COLUMNS.indexOf(q)]).collect(Collectors.joining("|")),
                Collectors.counting()));
    }
    private static void checkKAnonymous(String what, List<String[]> rows, List<String> qis) {
        groups(rows, qis).forEach((values, size) ->
                assertTrue(size >= K, what + ": only " + size + " records with " + values));
    }

    private static void checkKm(String what, List<String[]> rows, int m, List<String> qis) {
        Map<String, Integer> support = new HashMap<>();
        for (String[] row : rows) {
            TreeSet<String> known = new TreeSet<>();
            qis.forEach(q -> known.add(q + "=" + row[COLUMNS.indexOf(q)]));
            known.addAll(Arrays.asList(row[4].split("\\|")));
            count(new ArrayList<>(known), m, 0, "", support);
        }
        support.forEach((values, n) -> assertTrue(n >= K, what + ": only " + n + " records with " + values));
    }

    private static void count(List<String> values, int left, int from, String chosen, Map<String, Integer> support) {
        for (int i = from; i < values.size() && left > 0; i++) {
            support.merge(chosen + " " + values.get(i), 1, Integer::sum);
            count(values, left - 1, i + 1, chosen + " " + values.get(i), support);
        }
    }

    private record Answer(int status, String body) {
        List<String[]> rows() {
            return body.lines().skip(1).filter(l -> !l.isBlank()).map(l -> l.split(",", -1)).toList();
        }
    }

    private Map<String, Answer> answers(Scenario s) {
        String base = "http://127.0.0.1:" + env.getProperty("local.server.port") + "/";
        Map<String, Answer> answers = new LinkedHashMap<>();
        for (String block : new ScenarioRunner(base, TOKEN, List.of()).run(s).split("\n### ")) {
            String[] parts = block.split("\n", 3);
            if (parts.length == 3 && parts[1].startsWith("status: ")) {
                answers.put(parts[0].replaceAll("  (GET|POST) .*", ""),
                        new Answer(Integer.parseInt(parts[1].substring(8).trim()), parts[2].stripTrailing()));
            }
        }
        return answers;
    }

    private Map<String, Answer> exports(Scenario s) {
        Map<String, Answer> exports = new LinkedHashMap<>(answers(s));
        exports.keySet().removeIf(name -> !name.startsWith("export"));
        return exports;
    }
}
