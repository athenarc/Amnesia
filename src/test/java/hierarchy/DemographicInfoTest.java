package hierarchy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import controller.AppCon;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InvalidClassException;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The demographics data file is read with Java deserialization: only plain JDK maps are accepted. */
class DemographicInfoTest {

    @TempDir
    Path dir;

    private String savedOs;
    private String savedParentDir;

    @BeforeEach
    void setUp() {
        savedOs = AppCon.os;
        savedParentDir = AppCon.parentDir;
        AppCon.os = "windows";
        AppCon.parentDir = dir.toString();
        DemographicInfo.countryDistributionZip = null;
    }

    @AfterEach
    void tearDown() {
        AppCon.os = savedOs;
        AppCon.parentDir = savedParentDir;
        DemographicInfo.countryDistributionZip = null;
    }

    private void write(Object o) throws Exception {
        try (ObjectOutputStream out = new ObjectOutputStream(
                new FileOutputStream(dir.resolve("countryDistributionZip.ser").toFile()))) {
            out.writeObject(o);
        }
    }

    @Test
    void readsTheExpectedMapOfMaps() throws Exception {
        Map<String, Map<String, Integer>> data = new HashMap<>();
        data.put("Greece", new HashMap<>(Map.of("11521", 1200, "15341", 800)));
        write(data);
        DemographicInfo.ReadObject();
        assertEquals(1200, DemographicInfo.countryDistributionZip.get("Greece").get("11521"));
    }

    @Test
    void refusesUnexpectedClasses() throws Exception {
        Map<String, Object> data = new HashMap<>();
        data.put("Greece", new File("C:/"));   // any non-JDK-map class must be refused
        write(data);
        assertThrows(InvalidClassException.class, DemographicInfo::ReadObject);
    }

    /** The data file stored in the repository (data/demographics) passes the class filter. */
    @Test
    void readsTheShippedDataFile() throws Exception {
        Path shipped = Path.of("data", "demographics", "countryDistributionZip.ser");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.exists(shipped), "data file not found");
        byte[] head = new byte[24];
        try (var in = Files.newInputStream(shipped)) {
            in.read(head);
        }
        org.junit.jupiter.api.Assumptions.assumeFalse(new String(head, java.nio.charset.StandardCharsets.ISO_8859_1)
                .startsWith("version https://git-lfs"), "only the Git LFS pointer is present (run git lfs pull)");
        AppCon.parentDir = shipped.toAbsolutePath().getParent().toString();
        DemographicInfo.ReadObject();
        assertFalse(DemographicInfo.countryDistributionZip.isEmpty());
    }
}
