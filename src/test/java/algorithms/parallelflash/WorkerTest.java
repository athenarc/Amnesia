package algorithms.parallelflash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import algorithms.flash.GridNode;
import data.Data;
import dictionary.DictionaryString;
import hierarchy.Hierarchy;
import java.lang.reflect.Proxy;
import java.text.ParseException;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A record that cannot be counted must stop the run: an empty count must never pass as k-anonymous.
 */
class WorkerTest {

    @Test
    void anErrorCountingTheRecordsStopsTheRun() {
        assertThrows(IllegalStateException.class, () -> worker(null, null).compute());
    }

    @Test
    void anErrorCountingTheGroupsOfAnotherSolutionStopsTheRun() {
        GeneralizedRow row = new GeneralizedRow(1);
        row.generalizedColumns[0] = "01/01/2000";
        Buffer parent = new Buffer(null, null);
        parent.frequencies.put(row, 1);
        assertThrows(IllegalStateException.class,
                () -> worker(node(0), parent, row).compute());
    }

    /** Groups that become one group: their records are added. */
    @Test
    void theRecordsOfGroupsThatBecomeOne() {
        Buffer parent = new Buffer(null, null);
        GeneralizedRow[] rows = new GeneralizedRow[4];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = new GeneralizedRow(1);
            rows[i].generalizedColumns[0] = i + ".0";
            parent.frequencies.put(rows[i], 10);
        }
        // 0, 1 and 3 become 100, and 2 becomes 200.
        Hierarchy<?> h = (Hierarchy<?>) Proxy.newProxyInstance(Hierarchy.class.getClassLoader(), new Class<?>[] {Hierarchy.class},
                (p, method, args) -> switch (method.getName()) {
                    case "getHierarchyType" -> "distinct";
                    case "getParent" -> args[0].equals(2.0) ? 200.0 : 100.0;
                    default -> null;
                });
        Worker worker = new Worker(null, Map.of(0, h), node(1), node(0), parent, rows, new int[] {0}, 0, 4, null, 0);
        Map<String, Integer> records = new HashMap<>();
        worker.compute().forEach((row, n) -> records.put(row.generalizedColumns[0], n));
        assertEquals(Map.of("100.0", 30, "200.0", 10), records);
    }

    private static Worker worker(GridNode parentNode, Buffer parentBuffer, GeneralizedRow... rows) {
        DictionaryString dictionary = new DictionaryString();
        dictionary.putIdToString(1, "01/01/2000");
        Data data = (Data) Proxy.newProxyInstance(Data.class.getClassLoader(), new Class<?>[] {Data.class},
                (p, method, args) -> switch (method.getName()) {
                    case "getColNamesType" -> Map.of(0, "date");
                    case "getDataSet" -> new double[][] {{1}};
                    case "getDictionary" -> dictionary;
                    default -> null;
                });
        Hierarchy<?> dates = (Hierarchy<?>) Proxy.newProxyInstance(Hierarchy.class.getClassLoader(),
                new Class<?>[] {Hierarchy.class}, (p, method, args) -> switch (method.getName()) {
                    case "getHierarchyType" -> "range";
                    case "getNodesType" -> "date";
                    default -> null;
                });
        return new Worker(data, Map.of(0, dates), node(1), parentNode, parentBuffer, rows, new int[] {0}, 0, 1,
                null, 0) {
            @Override
            public Date getDateFromString(String value) throws ParseException {
                throw new ParseException("not a date", 0);
            }
        };
    }

    private static GridNode node(int level) {
        GridNode node = new GridNode(level);
        node.setTransformation(new Integer[] {level}, level);
        return node;
    }
}
