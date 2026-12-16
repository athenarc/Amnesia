package amnesia.regression;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

/** A hierarchy can be generated for a column in which every record has the same value. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "amnesia.security.token=" + SingleCategoryTest.TOKEN,
        "amnesia.storage.desktop-root=${java.io.tmpdir}/amnesia-single-category-tests"
})
class SingleCategoryTest {

    static final String TOKEN = "single-category-test-token-000001";

    @Autowired
    Environment env;

    @ParameterizedTest
    @CsvSource({"tabular,city,string", "Disk,city,string", "tabular,number,int"})
    void hierarchyAndAnonymization(String datatype, String column, String type) {
        Scenario s = new Scenario("single")
                .upload("loadData", "loadData", "file", "regression/one_category.csv", "text/csv",
                        "datasetType", datatype, "del", ",", "columnsType",
                        "{\"tag\":\"string\",\"city\":\"string\",\"number\":\"int\",\"age\":\"int\"}")
                .post("hierarchy", "generateHierarchy", "hierType", "distinct", "varType", type,
                        "attribute", column, "hierName", "h", "sorting", "alphabetical", "fanout", "2")
                .post("anonymization", "anonymization", "bind", "{\"" + column + "\":\"h\"}", "k", "5");
        String transcript = new ScenarioRunner("http://127.0.0.1:" + env.getProperty("local.server.port") + "/",
                TOKEN, List.of()).run(s);
        assertFalse(transcript.contains("status: 500"), transcript);
        assertTrue(transcript.contains("### anonymization"), transcript);
    }
}
