package data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dictionary.DictionaryString;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;

/**
 * The column names that reach SQL after really loading a disk-based dataset (the steps the pages
 * and the REST API make), not only what {@link DiskData#safeColumnNames} returns.
 */
class DiskDataLoadedColumnNamesTest {

    @TempDir(cleanup = CleanupMode.NEVER) // SQLite keeps the database file open
    Path dir;

    private DiskData load(String header, boolean... check) throws Exception {
        Path csv = dir.resolve("data.csv");
        Files.writeString(csv, header + "\na,1,x\nb,2,y\nc,3,z\n");
        DiskData data = new DiskData(csv.toString(), ",", new DictionaryString());
        data.findColumnTypes();
        data.SaveClmnsAndTypeOfVar(new String[] {"string", "int", "string"}, check);
        assertEquals("Ok", data.save(check));
        return data;
    }

    @Test
    void namesThatWouldChangeAnSqlStatementAreNotUsed() throws Exception {
        DiskData data = load("tag,age integer DEFAULT (random()) CHECK (1),a'b", true, true, true);
        for (String name : data.getColumnNames()) {
            assertTrue(name.matches("[\\p{L}_][\\p{L}\\p{N}_]*"), name);
        }
        for (String name : data.getColNamesPosition().values()) {
            assertTrue(name.matches("[\\p{L}_][\\p{L}\\p{N}_]*"), name);
        }
        assertEquals(3, data.getRecordsTotal());
    }

    @Test
    void reservedNamesCanBeLoaded() throws Exception {
        DiskData data = load("id,order,zip-code", true, true, true);
        assertEquals("[id_, order_, zip_code]", Arrays.toString(data.getColumnNames()));
        assertEquals(3, data.getRecordsTotal());
        // Scripts use the names in their file.
        assertEquals(0, data.getColumnByName("id"));
        assertEquals(1, data.getColumnByName("order"));
        assertEquals(2, data.getColumnByName("zip-code"));
        assertEquals(2, data.getColumnByName("zip_code"));
    }

    @Test
    void columnsLeftOutDoNotShiftTheNames() throws Exception {
        DiskData data = load("id,order,zip-code", true, false, true);
        assertEquals("[id_, zip_code]", Arrays.toString(data.getColumnNames()));
        assertEquals(1, data.getColumnByName("zip-code"));
    }
}
