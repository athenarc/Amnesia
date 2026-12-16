package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import anonymizationrules.AnonymizationRules;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

/**
 * Imported anonymization rules: what has no rule is replaced by *****, the user is told,
 * and rules for other columns are refused.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "amnesia.security.token=" + ImportedRulesTest.TOKEN,
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-imported-rules-tests"
})
@Timeout(value = 300, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ImportedRulesTest {

    static final String TOKEN = "imported-rules-token-00000000001";
    private static final Map<String, String> TYPES = Map.of("tag", "string", "age", "int", "pay", "double",
            "city", "string", "born", "date", "items", "set");
    private static final String ITEMS = "items\nbread->Food\nmilk->Food\nbeer->Drink\n\n";
    private static final String AGE = "age\n20->0-50\n\n";
    private static final String CITY = "city\nAthens->Greece\n\n";

    @Autowired
    Environment env;

    private HttpClient client;

    @BeforeEach
    void newSession() {
        client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    }

    // ---- values without a rule ----------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"REST", "pages"})
    void anItemWithoutARule(String way) throws Exception {
        load("set", "items\nbread|milk\nbread|beer\nmilk|hiv\nhiv|drug\n");
        HttpResponse<String> r = use(ITEMS, way);
        assertEquals(List.of("*****", "*****|Food", "Drink|Food", "Food"), rows(r));
        checkReport(r, 2, 2, Map.of("items", 2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"REST", "pages"})
    void valuesWithoutARuleInMixedData(String way) throws Exception {
        load("RelSet", "tag,age,items\nT1,20,bread|milk\nT2,97,bread|beer\nT3,20,milk|hiv\nT4,97,hiv\nT5,,bread\n");
        HttpResponse<String> r = use(AGE + ITEMS, way);
        assertEquals(List.of("T1,0-50,Food", "T2,*****,Drink|Food", "T3,0-50,*****|Food", "T4,*****,*****",
                "T5,*****,Food"), rows(r));
        checkReport(r, 3, 4, Map.of("age", 2, "items", 1));
    }

    @ParameterizedTest
    @CsvSource({"tabular,REST", "tabular,pages", "Disk,REST", "Disk,pages"})
    void valuesWithoutARuleInTables(String type, String way) throws Exception {
        load(type, "tag,age,pay,city,born\nT1,20,1.5,Athens,03/02/1960\nT2,97,2.5,Sparta,04/02/1960\nT3,,,,\n");
        HttpResponse<String> r = use(AGE + "pay\n1.5->1.0-2.0\n\n" + CITY + "born\n03/02/1960->1960-1965\n\n", way);
        assertEquals(List.of("T1,0-50,1.0-2.0,Greece,1960-1965", "T2,*****,*****,*****,*****",
                "T3,*****,*****,*****,*****"), rows(r));
        checkReport(r, 8, 2, Map.of("age", 2, "pay", 2, "city", 2, "born", 2));
    }

    /** Columns that the rules do not name, with missing values: not changed, and the user is told. */
    @ParameterizedTest
    @ValueSource(strings = {"tabular", "Disk", "RelSet"})
    void columnsWithoutRules(String type) throws Exception {
        boolean mixed = type.equals("RelSet");
        String set = mixed ? ",a" : "";
        load(type, "tag,age,pay,city,born" + (mixed ? ",items" : "") + "\nT1,20,1.5,Athens,03/02/1960" + set
                + "\nT2,,,," + set + "\n");
        HttpResponse<String> r = use(AGE, "pages");
        assertEquals(List.of("T1,0-50,1.5,Athens,03/02/1960" + set, "T2,*****,,," + set), rows(r));
        List<String> unchanged = new ArrayList<>(List.of("tag", "pay", "city", "born"));
        if (mixed) {
            unchanged.add("items");
        }
        assertEquals(unchanged, report(r).get("unchangedColumns"));
        assertTrue(get("action/getrulesmessage").body().contains("not changed: " + String.join(", ", unchanged) + "."));
    }

    /** A header can only hold ASCII: names of columns are escaped in it. */
    @Test
    void greekColumnNames() throws Exception {
        load("tabular", "\u03a0\u03cc\u03bb\u03b7,\u038c\u03bd\u03bf\u03bc\u03b1\nA,x\nB,y\n");
        HttpResponse<String> r = use("\u03a0\u03cc\u03bb\u03b7\nA->any\n", "REST");
        assertEquals(List.of("*****,y", "any,x"), rows(r));
        checkReport(r, 1, 1, Map.of("\u03a0\u03cc\u03bb\u03b7", 1));
        assertEquals(List.of("\u038c\u03bd\u03bf\u03bc\u03b1"), report(r).get("unchangedColumns"));
    }

    /** A missing value has a different name in the rules of tables and of mixed data. */
    @ParameterizedTest
    @CsvSource({"tabular,''", "tabular,(null)", "tabular,NaN", "Disk,''", "Disk,(null)", "Disk,NaN", "RelSet,''",
        "RelSet,(null)", "RelSet,NaN"})
    void aRuleForMissingValues(String type, String name) throws Exception {
        String set = type.equals("RelSet") ? ",items" : "";
        load(type, "tag,age,city" + set + "\nT1,,Athens" + set.replace("items", "a") + "\nT2,20," + set.replace("items", "a") + "\n");
        HttpResponse<String> r = use("age\n20->0-50\n" + name + "->any\n\ncity\nAthens->Greece\n" + name + "->all\n\n", "REST");
        String end = set.replace("items", "a");
        assertEquals(List.of("T1,any,Greece" + end, "T2,0-50,all" + end), rows(r));
        checkReport(r, 0, 0, Map.of());
    }

    @Test
    void everyValueHasARule() throws Exception {
        load("tabular", "tag,age,city\nT1,20,Athens\nT2,20,Athens\n");
        HttpResponse<String> r = use(AGE + CITY, "pages");
        checkReport(r, 0, 0, Map.of());
        String message = get("action/getrulesmessage").body();
        assertTrue(message.startsWith("Every value has a rule."), message);
        assertTrue(message.contains("has not been checked for k-anonymity"), message);
    }

    /** The message is about the whole dataset, not about the page that is shown. */
    @Test
    void theMessageIsAboutTheWholeDataset() throws Exception {
        load("tabular", "tag,age,city\n" + IntStream.range(0, 120).mapToObj(i -> "T" + i + ",20," + (i < 110 ? "Athens" : "X" + i % 2))
                .collect(Collectors.joining("\n")) + "\n");
        importInThePages(AGE + CITY);
        String message = get("action/getrulesmessage").body();
        assertTrue(message.startsWith("2 values in 10 records have no rule and were replaced by ***** (city: 2)."), message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"tabular", "Disk", "RelSet", "set"})
    void everyPageOfThePreview(String type) throws Exception {
        boolean set = type.equals("set");
        load(type, (set ? "items\n" : type.equals("RelSet") ? "tag,age,items\n" : "tag,age\n") + IntStream.range(0, 25)
                .mapToObj(i -> (set ? "" : "T" + i + ",20") + (type.equals("RelSet") ? "," : "")
                        + (set || type.equals("RelSet") ? i == 23 ? "bread|hiv" : "bread|beer" : ""))
                .collect(Collectors.joining("\n")) + "\n");
        importInThePages(set ? ITEMS : type.equals("RelSet") ? AGE + ITEMS : AGE);
        HttpResponse<String> page = post("action/getanondataset", "start", "20", "length", "10");
        assertEquals(200, page.statusCode());
        JSONObject json = (JSONObject) new JSONParser().parse(page.body());
        List<?> rows = (List<?>) json.get("dataAnon");
        assertEquals(5, rows.size(), page.body());
        assertEquals(set || type.equals("RelSet"), rows.get(3).toString().contains("*****"), page.body());
        assertFalse(page.body().contains("hiv") && !page.body().contains("*****"), page.body());
        assertEquals(200, post("action/getanondataset", "start", "30", "length", "10").statusCode());
    }

    // ---- refused ------------------------------------------------------------------------------

    /** With other column names no column had rules: the original table was exported. */
    @ParameterizedTest
    @CsvSource({"tabular,REST", "tabular,pages", "Disk,REST", "Disk,pages", "RelSet,REST", "RelSet,pages", "set,REST", "set,pages"})
    void rulesForOtherColumns(String type, String way) throws Exception {
        String column = type.equals("set") ? "items" : "age";
        load(type, switch (type) {
            case "set" -> "items\nbread|milk\nbread|beer\n";
            case "RelSet" -> "tag,age,items\nT1,20,bread|milk\nT2,20,bread|beer\n";
            default -> "tag,age\nT1,20\nT2,20\n";
        });
        for (String rules : new String[] {"Ηλικία\n20->0-50\nbread->Food\n\n", (column.equals("age") ? AGE : ITEMS) + CITY, ""}) {
            HttpResponse<String> r = use(rules, way);
            // In the pages, Save is refused: nothing was imported, and nothing anonymized (it failed before).
            assertEquals(400, r.statusCode(), r.body());
            String problem = way.equals("REST") ? r.body() : imported;
            assertTrue(rules.isEmpty() ? problem.contains("does not contain anonymization rules")
                    : problem.contains("that the dataset does not have: " + (rules.contains("city") ? "city" : "Ηλικία")
                    + ". The columns of the dataset are: "), problem);
            assertEquals("", get("action/getrulesmessage").body());
        }
    }

    /** Checked again at every export: the columns can be chosen again after the import. */
    @Test
    void theColumnsChangeAfterTheImport() throws Exception {
        load("tabular", "tag,age,city\nT1,20,Athens\nT2,20,Athens\n");
        importInThePages(AGE + CITY);
        assertEquals(200, get("action/saveanonymizedataset").statusCode());
        post("action/getsmalldataset", "del", ",", "datatype", "tabular", "delset", ",");
        post("action/loaddataset", "vartypes", "string,int,string", "checkColumns", "true,true,false");
        HttpResponse<String> r = get("action/saveanonymizedataset");
        assertTrue(r.statusCode() >= 400, r.body());
    }

    /** Refused rules change nothing: the rules imported before are still the ones that are used. */
    @Test
    void refusedRulesKeepTheEarlierOnes() throws Exception {
        load("tabular", "tag,age,city\nT1,20,Athens\nT2,20,Athens\n");
        importInThePages(AGE + CITY);
        String message = get("action/getrulesmessage").body();
        assertNotEquals("", importInThePages("Age\n20->0-50\n\n"));
        assertEquals(message, get("action/getrulesmessage").body());
        assertEquals(List.of("T1,0-50,Greece", "T2,0-50,Greece"), rows(get("action/saveanonymizedataset")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Rules:\nage\n20->0-50\n", "Anonymization rules:\nage\n20 to 0-50\n"})
    void filesThatAreNotRules(String file) throws Exception {
        load("tabular", "tag,age\nT1,20\nT2,20\n");
        HttpResponse<String> r = upload("loadAnonRules", "rules", "rules.txt", file);
        assertTrue(r.statusCode() >= 400, r.body());
    }

    /** With the message of other rules, the user would not know. */
    @Test
    void aRunRemovesTheMessage() throws Exception {
        load("tabular", "tag,age,city\nT1,20,Athens\nT2,20,Athens\n");
        importInThePages(AGE + CITY);
        assertNotEquals("", get("action/getrulesmessage").body());
        post("generateHierarchy", hierarchy("age"));
        post("anonymization", "bind", "{\"age\":\"hage\"}", "k", "2");
        assertEquals("", get("action/getrulesmessage").body());
    }

    // ---- the rules of a result ----------------------------------------------------------------

    /** Applied to the dataset they were made from, rules give the normal export, missing values included. */
    @ParameterizedTest
    @CsvSource({"age,0", "pay,0", "city,0", "born,0", "age-city,0", "pay-born,0", "age,0.1", "pay,0.1", "city,0.1",
        "born,0.1", "age-city,0.1", "pay-born,0.1"})
    void rulesOfTables(String columns, double missing) throws Exception {
        List<String> qis = List.of(columns.split("-"));
        String header = "tag,age,pay,city,born";
        String data = header + "\n" + String.join("\n", records(120, missing, false)) + "\n";
        int compared = 0;
        for (String levels : solutions(data, qis)) {
            newSession();
            load("tabular", data);
            anonymize(qis);
            List<String> direct = rows(post("getSolution", "sol", levels));
            HttpResponse<String> rules = post("getAnonRules", "sol", levels);
            assertEquals(200, rules.statusCode(), rules.body());
            for (String type : new String[] {"tabular", "Disk"}) {
                newSession();
                load(type, data);
                HttpResponse<String> r = upload("loadAnonRules", "rules", "rules.txt", rules.body());
                assertEquals(direct, rows(r), type + " " + levels);
                checkReport(r, 0, 0, Map.of());
                compared++;
            }
        }
        assertTrue(compared >= 6, "only " + compared);
    }

    @ParameterizedTest
    @CsvSource({"age,0", "pay,0", "city,0", "born,0", "age-city,0", "age,0.1", "pay,0.1", "city,0.1", "born,0.1", "age-city,0.1"})
    void rulesOfMixedData(String columns, double missing) throws Exception {
        List<String> qis = new ArrayList<>(List.of(columns.split("-")));
        qis.add("items");
        String data = "tag,age,pay,city,born,items\n" + String.join("\n", records(60, missing, true)) + "\n";
        for (String k : new String[] {"2", "8"}) {
            newSession();
            load("RelSet", data);
            List<String> direct = rows(anonymize(qis, k));
            HttpResponse<String> rules = post("getAnonRules");
            assertEquals(200, rules.statusCode(), rules.body());
            newSession();
            load("RelSet", data);
            HttpResponse<String> r = upload("loadAnonRules", "rules", "rules.txt", rules.body());
            assertEquals(direct, rows(r), "k " + k);
            checkReport(r, 0, 0, Map.of());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "5", "20"})
    void rulesOfSets(String k) throws Exception {
        String data = "items\n" + records(60, 0, true).stream().map(x -> x.substring(x.lastIndexOf(',') + 1))
                .collect(Collectors.joining("\n")) + "\n";
        load("set", data);
        List<String> direct = rows(anonymize(List.of("items"), k));
        HttpResponse<String> rules = post("getAnonRules");
        newSession();
        load("set", data);
        assertEquals(direct, rows(upload("loadAnonRules", "rules", "rules.txt", rules.body())));
    }

    /** What the message says about suppressed records. */
    @Test
    void suppressedRecordsAreNotRemoved() throws Exception {
        String data = "tag,age,city\n" + IntStream.range(0, 40).mapToObj(i -> "T" + i + "," + (i == 0 ? 95 : 20) + ",Athens")
                .collect(Collectors.joining("\n")) + "\n";
        load("tabular", data);
        anonymize(List.of("age"));
        assertEquals(39, rows(post("getSuppressedSolution", "sol", "[0]")).size());
        HttpResponse<String> rules = post("getAnonRules", "sol", "[0]", "suppressed", "true");
        assertEquals(200, rules.statusCode(), rules.body());
        newSession();
        load("tabular", data);
        assertEquals(40, rows(upload("loadAnonRules", "rules", "rules.txt", rules.body())).size());
    }

    /** "a->b" must not become a rule that gives "b". */
    @Test
    void valuesWithAnArrow(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("rules.txt");
        Files.writeString(file, "﻿Anonymization rules:\ncity\na->b->Root\n->(null)\nx->\n");
        AnonymizationRules rules = new AnonymizationRules();
        assertTrue(rules.importRules(file.toString()));
        assertEquals(Map.of("city", Map.of("a->b", "Root", "", "(null)", "x", "")), rules.getAnonymizedRules());
    }

    /** The rules are not available on disk: one answer, and no rules behind it. */
    @Test
    void noRulesOnDisk() throws Exception {
        load("Disk", "tag,age\nT1,20\nT2,20\n");
        HttpResponse<String> r = post("getAnonRules");
        assertEquals(500, r.statusCode());
        assertEquals(1, r.body().split("\"Status\"", -1).length - 1, r.body());
    }

    // ---- data and calls -----------------------------------------------------------------------

    private static List<String> records(int size, double missing, boolean items) {
        Random r = new Random(size + (int) (missing * 100));
        List<String> records = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            List<String> values = new ArrayList<>(List.of(String.valueOf(r.nextInt(100)),
                    String.valueOf(r.nextInt(1000) / 10.0), "City" + (char) ('A' + r.nextInt(6)),
                    String.format("%02d/%02d/%d", 1 + r.nextInt(28), 1 + r.nextInt(12), 1951 + r.nextInt(55))));
            values.replaceAll(v -> r.nextDouble() < missing ? "" : v);
            if (items) {
                values.add(new TreeSet<>(List.of("I" + (char) ('A' + r.nextInt(6)), "J" + (char) ('A' + r.nextInt(6))))
                        .stream().collect(Collectors.joining("|")));
            }
            records.add("T" + i + "," + String.join(",", values));
        }
        return records;
    }

    private static String[] hierarchy(String column) {
        List<String> h = new ArrayList<>(List.of("attribute", column, "hierName", "h" + column, "varType",
                column.equals("items") ? "string" : TYPES.get(column)));
        h.addAll(switch (column) {
            case "age", "pay" -> List.of("hierType", "range", "startLimit", "0", "endLimit", "100", "step", "10", "fanout", "2");
            case "born" -> List.of("hierType", "range", "startYear", "1950", "endYear", "2010", "years", "5", "months",
                    "0", "days", "0", "fanout", "3");
            default -> List.of("hierType", "distinct", "sorting", "alphabetical", "fanout", "2");
        });
        return h.toArray(String[]::new);
    }

    private List<String> solutions(String data, List<String> qis) throws Exception {
        load("tabular", data);
        List<String> solutions = new ArrayList<>();
        Matcher m = Pattern.compile("\"levels\":\"(\\[[\\d,]+])\"").matcher(anonymize(qis).body());
        while (m.find()) {
            solutions.add(m.group(1));
        }
        return solutions;
    }

    private HttpResponse<String> anonymize(List<String> qis) throws Exception {
        return anonymize(qis, "5");
    }

    private HttpResponse<String> anonymize(List<String> qis, String k) throws Exception {
        for (String q : qis) {
            assertEquals(200, post("generateHierarchy", hierarchy(q)).statusCode());
        }
        HttpResponse<String> r = post("anonymization", "bind", qis.stream().map(q -> "\"" + q + "\":\"h" + q + "\"")
                .collect(Collectors.joining(",", "{", "}")), "k", k, "m", "2");
        assertEquals(200, r.statusCode(), r.body());
        return r;
    }

    /** The exported records, sorted, with sorted items. */
    private static List<String> rows(HttpResponse<String> r) {
        assertEquals(200, r.statusCode(), r.body());
        return r.body().lines().skip(1).filter(l -> !l.isBlank()).map(l -> Arrays.stream(l.split(",", -1))
                .map(v -> Arrays.stream(v.split("\\|", -1)).sorted().collect(Collectors.joining("|")))
                .collect(Collectors.joining(","))).sorted().toList();
    }

    private static JSONObject report(HttpResponse<String> r) throws Exception {
        return (JSONObject) new JSONParser().parse(r.headers().firstValue("X-Amnesia-Imported-Rules").orElseThrow());
    }

    private static void checkReport(HttpResponse<String> r, long values, long records, Map<String, Integer> columns)
            throws Exception {
        JSONObject report = report(r);
        assertEquals(values, report.get("valuesWithoutRule"), report.toString());
        assertEquals(records, report.get("recordsWithoutRule"), report.toString());
        JSONObject counts = (JSONObject) report.get("columns");
        assertEquals(columns.size(), counts.size(), report.toString());
        columns.forEach((c, n) -> assertEquals((long) n, counts.get(c), report.toString()));
        assertEquals(false, report.get("checkedForK"));
    }

    private void load(String type, String data) throws Exception {
        String types = Arrays.stream(data.lines().findFirst().orElseThrow().split(","))
                .map(c -> "\"" + c + "\":\"" + TYPES.getOrDefault(c, "string") + "\"").collect(Collectors.joining(",", "{", "}"));
        HttpResponse<String> r = upload("loadData", "file", "data.csv", data, "datasetType", type, "del",
                type.equals("set") ? "|" : ",", "delSet", "|", "columnsType", types);
        assertEquals(200, r.statusCode(), r.body());
    }

    private String imported;

    private String importInThePages(String rules) throws Exception {
        upload("action/upload", "file", "rules.txt", "Anonymization rules:\n" + rules, "data", "false");
        imported = post("action/loadanonymizationrules", "filename", "rules.txt").body();
        return imported;
    }

    private HttpResponse<String> use(String rules, String way) throws Exception {
        if (way.equals("REST")) {
            return upload("loadAnonRules", "rules", "rules.txt", "Anonymization rules:\n" + rules);
        }
        importInThePages(rules);
        return get("action/saveanonymizedataset");
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String... form) throws Exception {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < form.length; i += 2) {
            body.append(form[i]).append('=').append(URLEncoder.encode(form[i + 1], StandardCharsets.UTF_8)).append('&');
        }
        return client.send(request(path).header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> upload(String path, String field, String name, String content, String... form) throws Exception {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < form.length; i += 2) {
            body.append("--b\r\nContent-Disposition: form-data; name=\"").append(form[i]).append("\"\r\n\r\n")
                    .append(form[i + 1]).append("\r\n");
        }
        body.append("--b\r\nContent-Disposition: form-data; name=\"").append(field).append("\"; filename=\"").append(name)
                .append("\"\r\nContent-Type: text/plain\r\n\r\n").append(content).append("\r\n--b--\r\n");
        return client.send(request(path).header("Content-Type", "multipart/form-data; boundary=b")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder().header("X-Amnesia-Token", TOKEN)
                .uri(URI.create("http://127.0.0.1:" + env.getProperty("local.server.port") + "/" + path));
    }
}
