package data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dictionary.DictionaryString;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;

/**
 * The anonymized table of a disk-based dataset is shown and exported only after it was checked.
 * Original values are never given in place of a missing or incomplete result.
 */
class DiskDataVerifyTest {

    @TempDir(cleanup = CleanupMode.NEVER) // SQLite keeps the database file open
    Path dir;

    private DiskData data;

    @BeforeEach
    void load() throws Exception {
        Path csv = dir.resolve("data.csv");
        Files.writeString(csv, "tag,age\na,1\nb,1\nc,2\nd,2\n");
        data = new DiskData(csv.toString(), ",", new DictionaryString());
        data.findColumnTypes();
        data.SaveClmnsAndTypeOfVar(new String[] {"string", "int"}, new boolean[] {true, true});
        assertEquals("Ok", data.save(new boolean[] {true, true}));
    }

    private void sql(String statement) throws Exception {
        try (Connection c = DriverManager.getConnection(data.getUrlDataBase()); Statement s = c.createStatement()) {
            s.executeUpdate(statement);
        }
    }

    @Test
    void noResultBeforeARun() {
        assertThrows(IllegalStateException.class, () -> data.getOriginalAnonSet(0, 4));
    }

    @Test
    void aCompleteResultIsAccepted() {
        data.cloneOriginalToAnonymize();
        data.verifyAnonymized(2, Set.of(1), 0);
        assertEquals(4, data.getOriginalAnonSet(0, 4)[1].length);
    }

    @Test
    void aLostRecordIsRefused() throws Exception {
        data.cloneOriginalToAnonymize();
        sql("DELETE FROM anonymized_dataset WHERE id_an = 1");
        assertThrows(IllegalStateException.class, () -> data.verifyAnonymized(1, Set.of(1), 0));
        assertThrows(IllegalStateException.class, () -> data.getOriginalAnonSet(0, 4));
    }

    @Test
    void aGroupSmallerThanKIsRefused() {
        data.cloneOriginalToAnonymize();
        assertThrows(IllegalStateException.class, () -> data.verifyAnonymized(3, Set.of(1), 0));
        assertThrows(IllegalStateException.class, () -> data.getOriginalAnonSet(0, 4));
    }

    @Test
    void valuesThatCouldBeTakenForLabelsAreRefused() throws Exception {
        sql("UPDATE dataset SET age = " + DictionaryString.FIRST_LABEL_ID);
        data.cloneOriginalToAnonymize();
        assertThrows(IllegalStateException.class, () -> data.verifyAnonymized(2, Set.of(1), 0));
    }

    @Test
    void suppressedRecordsDoNotShiftTheOthers() throws Exception {
        data.cloneOriginalToAnonymize();
        sql("DELETE FROM anonymized_dataset WHERE id_an <= 2");
        data.verifyAnonymized(2, Set.of(1), 2);
        double[][][] rows = data.getOriginalAnonSet(0, 4);
        assertTrue(Double.isNaN(rows[1][0][1]));
        assertTrue(Double.isNaN(rows[1][1][1]));
        assertEquals(rows[0][2][1], rows[1][2][1]);
        assertEquals(2.0, rows[1][3][1]);
        assertEquals(2, data.suppressedRecords());
    }

    @Test
    void afterAFailedRunThereIsNoResult() {
        data.cloneOriginalToAnonymize();
        data.verifyAnonymized(2, Set.of(1), 0);
        data.abandonAnonymized();
        assertThrows(IllegalStateException.class, () -> data.getOriginalAnonSet(0, 4));
    }
}
