package data;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dictionary.DictionaryString;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Table with a set: the types that are proposed (the first) and offered for a column. */
class RelSetTypesTest {

    @TempDir
    Path folder;

    @ParameterizedTest
    @CsvSource({
        // values of the column, types
        "a/b|a/b,            set string",
        "a|b/a/b,            set string",
        "a/b|c/b,            set string",
        "a/b/a/b/b|a/b,      set string",
        "a/b/a/b/a/b|a,      set string",
        "a/b/a/b/a/b/a|b,    string set",   // only six records are read
        "a/b/c,              string set",
        "1/2/3,              int string double set",
        "1/2|3/3,            set string",
        "1/2.5/3,            double string set",
        "1.5/2|3/3,          set string",
        "01-02-2000/03-04-2001, date string set",
        "01-02-2000/03-04-2001|05-06-2002, set string",
        "'/a|b/c',           set string",
        "'//',               string int double date set"})
    void types(String values, String expected) throws Exception {
        StringBuilder csv = new StringBuilder("id,items\n");
        int n = 0;
        for (String v : values.split("/", -1)) {
            csv.append('P').append(n++).append(',').append(v.trim()).append('\n');
        }
        assertArrayEquals(expected.split(" "), offered(csv.toString(), "|"), values);
    }

    /** Without a delimiter of sets nothing looks like a set. */
    @ParameterizedTest
    @CsvSource({"''", "(null)"})
    void noDelimiter(String delimiter) throws Exception {
        assertArrayEquals(new String[] {"string", "set"},
                offered("id,items\nP1,a|b\nP2,c\n", delimiter.equals("(null)") ? null : delimiter));
    }

    /** A delimiter that dates contain: they are still dates. */
    @org.junit.jupiter.api.Test
    void datesWithTheDelimiter() throws Exception {
        assertArrayEquals(new String[] {"date", "string", "set"},
                offered("id,items\nP1,01-02-2000\nP2,03-04-2001\n", "-"));
    }

    private String[] offered(String csv, String setDelimiter) throws Exception {
        Path file = Files.writeString(folder.resolve("data.csv"), csv);
        RelSetData data = new RelSetData(file.toString(), ",", setDelimiter, new DictionaryString());
        assertEquals("Ok", data.findColumnTypes());
        return data.getTypesOfVariables(data.getSmallDataSet())[1];
    }
}