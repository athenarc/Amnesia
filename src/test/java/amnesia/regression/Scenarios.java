package amnesia.regression;

import java.util.List;

/**
 * The regression scenarios. Each one loads the same synthetic dataset (400 made-up patients:
 * id, age, gender, zip, disease) and runs a full anonymization.
 *
 * <p>Golden transcripts in src/test/resources/regression/golden were recorded from the previous
 * release (Spring 4 WAR, desktop "windows" edition), on a freshly started server, running the
 * scenarios in the order of {@link #all()}. Re-record only on purpose; see {@link RecordBaselineTest}.</p>
 *
 * <p>The previous release only gave these results for the first analysis after start-up (the string
 * dictionary carried over between analyses); loading a dataset now starts from that same clean
 * state, so the order does not matter. {@link SequentialAnalysesTest} checks it.</p>
 */
final class Scenarios {

    static final String DATASET = "regression/patients.csv";

    private Scenarios() {
    }

    static List<Scenario> all() {
        return List.of(restPipeline(), webPagesPipeline());
    }

    /** The REST API used by scripts: load, hierarchies, k-anonymity (parallel Flash), results. */
    static Scenario restPipeline() {
        String types = "{\"age\":\"int\",\"gender\":\"string\",\"zip\":\"string\",\"disease\":\"string\"}";
        String bind = "{\"age\":\"age_hier\",\"gender\":\"gender_hier\",\"zip\":\"zip_hier\"}";
        String sol = "[1,1,4]";
        return new Scenario("rest_pipeline")
                .upload("loadData", "loadData", "file", DATASET, "text/csv",
                        "datasetType", "tabular", "del", ",", "columnsType", types)
                .post("hierarchy_age", "generateHierarchy",
                        "hierType", "range", "varType", "int", "attribute", "age", "hierName", "age_hier",
                        "startLimit", "0", "endLimit", "100", "step", "10", "fanout", "2")
                .post("hierarchy_gender", "generateHierarchy",
                        "hierType", "distinct", "varType", "string", "attribute", "gender",
                        "hierName", "gender_hier", "sorting", "alphabetical", "fanout", "2")
                .post("hierarchy_zip", "generateHierarchy",
                        "hierType", "mask", "varType", "string", "attribute", "zip",
                        "hierName", "zip_hier", "length", "5")
                .post("anonymization_k5", "anonymization", "bind", bind, "k", "5")
                .post("informationLoss", "informationLoss", "sol", sol)
                .post("suppressPercentage", "getSuppressPercentage", "sol", sol)
                .post("solution", "getSolution", "sol", sol).rowsInAnyOrder()
                .post("statistics", "getStatistics", "sol", sol, "quasi_ids", "age")
                .post("anonymizationRules", "getAnonRules", "sol", sol)
                .post("unsafeSolution", "getSuppressPercentage", "sol", "[1,1,0]")
                .post("suppressedSolution", "getSuppressedSolution", "sol", "[1,1,0]").rowsInAnyOrder();
    }

    /** The calls the web pages make (exercises the JSON views of the page data). */
    static Scenario webPagesPipeline() {
        return new Scenario("web_pages_pipeline")
                .upload("upload", "action/upload", "file", DATASET, "text/csv", "data", "true")
                .post("smallDataset", "action/getsmalldataset", "del", ",", "datatype", "tabular", "delset", ",")
                .post("exampleDataset", "action/getexampledataset")
                .post("loadDataset", "action/loaddataset",
                        "vartypes", "int", "vartypes", "int", "vartypes", "string", "vartypes", "string",
                        "vartypes", "string",
                        "checkColumns", "true", "checkColumns", "true", "checkColumns", "true",
                        "checkColumns", "true", "checkColumns", "true")
                .post("datasetPage", "action/getdataset", "start", "0", "length", "10")
                .post("columnNames", "action/getcolumnnames")
                .post("columnNamesAndTypes", "action/getcolumnnamesandtypes")
                .post("hierarchy_age", "action/autogeneratehierarchy",
                        "typehier", "range", "vartype", "int", "onattribute", "1", "step", "10",
                        "sorting", "alphabetical", "hiername", "age_h", "fanout", "2", "limits", "0-100",
                        "months", "0", "days", "0", "years", "0", "length", "0")
                .post("hierarchy_gender", "action/autogeneratehierarchy",
                        "typehier", "distinct", "vartype", "string", "onattribute", "2", "step", "0",
                        "sorting", "alphabetical", "hiername", "gender_h", "fanout", "2", "limits", "",
                        "months", "0", "days", "0", "years", "0", "length", "0")
                .post("hierarchy_zip", "action/autogeneratehierarchy",
                        "typehier", "mask", "vartype", "string", "onattribute", "3", "step", "0",
                        "sorting", "alphabetical", "hiername", "zip_h", "fanout", "2", "limits", "",
                        "months", "0", "days", "0", "years", "0", "length", "5")
                .post("hierarchies", "action/gethierarchies", "selectedhier", "age_h")
                .post("hierarchyTypes", "action/gethiertypes")
                .post("hierarchyNamesAndLevels", "action/gethiernamesandlevels")
                .post("algorithm_flash_k5", "action/algorithmexecution",
                        "k", "5", "m", "0", "algo", "Flash",
                        "relations", "", "relations", "age_h", "relations", "gender_h",
                        "relations", "zip_h", "relations", "")
                .get("solutionGraph", "action/getsolutiongraph")
                .get("informationLoss", "action/informationloss")
                .post("setSelectedNode", "action/setselectednode", "selectednode", "${informationLoss}")
                .post("selectedNode", "action/getselectednode")
                .post("anonymizedPage", "action/getanondataset", "start", "0", "length", "10")
                .post("solutionStatistics", "action/findsolutionstatistics")
                .get("downloadAnonymized", "action/saveanonymizedataset").rowsInAnyOrder();
    }
}
