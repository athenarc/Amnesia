package data;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Disk-based datasets write column names into SQL: they must be plain identifiers. */
class DiskDataColumnNamesTest {

    @Test
    void plainNamesAreKept() {
        assertArrayEquals(new String[] {"age", "zip_code", "ηλικία", "Disease2"},
                DiskData.safeColumnNames(new String[] {"age", "zip_code", "ηλικία", "Disease2"}));
    }

    @Test
    void namesThatWouldChangeAnSqlStatementBecomeIdentifiers() {
        String[] out = DiskData.safeColumnNames(new String[] {
            "x FROM dataset; DROP TABLE dataset; --", "first name", "a'b", "(x)", "2nd"});
        for (String n : out) {
            assertTrue(n.matches("[\\p{L}_][\\p{L}\\p{N}_]*"), n);
        }
        assertArrayEquals(new String[] {"x_FROM_dataset__DROP_TABLE_dataset____", "first_name", "a_b", "_x_", "c_2nd"}, out);
    }

    @Test
    void keywordsEmptyAndDuplicateNames() {
        // "id" is the table's own primary key column, so a data column of that name is renamed too.
        assertArrayEquals(new String[] {"select_", "ORDER_", "column_3", "age", "age_2", "id_"},
                DiskData.safeColumnNames(new String[] {"select", "ORDER", "", "age", "age", "id"}));
    }
}
