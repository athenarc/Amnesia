package anonymizationrules;

import data.Data;
import data.DiskData;
import data.RelSetData;
import data.SETData;
import hierarchy.distinct.HierarchyImplString;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.simple.JSONObject;

/**
 * Anonymization rules imported for a dataset. A value (or an item of a set) that has no rule was not in
 * the dataset the rules were made from: it is replaced by {@link #NO_RULE} and counted. Columns that the
 * rules do not name are not changed. Rules that name a column the dataset does not have are refused:
 * applying them would give original values as anonymized.
 */
public final class ImportedRules {

    public static final String NO_RULE = "*****";
    private static final double MISSING = 2147483646.0;
    private static final int CHUNK = 50_000;

    private final Map<String, Map<String, String>> rules;
    private final Data data;
    private final Map<String, Set<String>> withoutRule = new LinkedHashMap<>();
    private int recordsWithoutRule;

    public ImportedRules(Map<String, Map<String, String>> rules, Data data) {
        String problem = problem(rules, data);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        this.rules = rules;
        this.data = data;
    }

    /** Why these rules cannot be used for this dataset, or null. */
    public static String problem(Map<String, Map<String, String>> rules, Data data) {
        if (data == null) {
            return "There is no dataset to anonymize.";
        }
        if (rules.isEmpty()) {
            return "The file does not contain anonymization rules.";
        }
        List<String> columns = new ArrayList<>(data.getColNamesPosition().values());
        List<String> unknown = new ArrayList<>(rules.keySet());
        unknown.removeAll(columns);
        return unknown.isEmpty() ? null : "The rules are for columns that the dataset does not have: "
                + String.join(", ", unknown) + ". The columns of the dataset are: " + String.join(", ", columns) + ".";
    }

    /** The records from..to-1 as they are exported. What has no rule is counted. */
    public Object[][] anonymize(int from, int to) {
        Object[][] result = new Object[Math.max(0, to - from)][];
        if (result.length == 0) {
            return result;
        }
        boolean disk = data instanceof DiskData;
        double[][] values = disk ? ((DiskData) data).getDataset(from, to) : data.getDataSet();
        if (values == null) {
            throw new IllegalStateException("The dataset cannot be read");
        }
        for (int i = 0; i < result.length; i++) {
            result[i] = record(values[disk ? i : from + i], from + i);
        }
        return result;
    }

    /** Counts the values without a rule in the whole dataset. */
    public ImportedRules countAll() {
        int total = data.getDataLenght();
        for (int from = 0; from < total; from += CHUNK) {
            anonymize(from, Math.min(from + CHUNK, total));
        }
        return this;
    }

    private Object[] record(double[] values, int row) {
        boolean[] noRule = new boolean[1];
        Object[] record;
        if (data instanceof SETData) {
            record = new Object[] {set(0, values, ((SETData) data).getDelimiter(), noRule)};
        } else {
            record = new Object[data.getColNamesType().size()];
            for (int column = 0; column < record.length; column++) {
                record[column] = data.getColNamesType().get(column).contains("set")
                        ? set(column, ((RelSetData) data).getSet()[row], ((RelSetData) data).getSetDelimeter(), noRule)
                        : value(column, values[column], noRule);
            }
        }
        recordsWithoutRule += noRule[0] ? 1 : 0;
        return record;
    }

    private Object value(int column, double value, boolean[] noRule) {
        String type = data.getColNamesType().get(column);
        boolean number = type.contains("int") || type.contains("double");
        String text = value == MISSING || Double.isNaN(value) ? null
                : type.contains("int") ? String.valueOf((int) value)
                : type.contains("double") ? String.valueOf(value) : text(value, type);
        Map<String, String> columnRules = rules.get(data.getColNamesPosition().get(column));
        if (columnRules != null) {
            return look(column, columnRules, text, noRule);
        }
        if (text == null || (!number && text.equals("NaN"))) {
            return "(null)";
        }
        return text;
    }

    private String set(int column, double[] items, String delimiter, boolean[] noRule) {
        Map<String, String> columnRules = rules.get(data.getColNamesPosition().get(column));
        Set<String> result = new HashSet<>();
        for (double item : items) {
            String text = text(item, "set");
            result.add(columnRules == null ? text : look(column, columnRules, text, noRule));
        }
        return String.join(delimiter, result);
    }

    private String look(int column, Map<String, String> columnRules, String text, boolean[] noRule) {
        String result = text == null ? null : columnRules.get(text);
        if (result == null && (text == null || text.isEmpty() || text.equals("NaN") || text.equals("(null)"))) {
            // A missing value has a different name in the rules of each kind of data.
            for (String name : new String[] {"", "(null)", "NaN"}) {
                result = result == null ? columnRules.get(name) : result;
            }
        }
        if (result == null) {
            noRule[0] = true;
            withoutRule.computeIfAbsent(data.getColNamesPosition().get(column), c -> new HashSet<>())
                    .add(text == null ? "" : text);
            return NO_RULE;
        }
        return result;
    }

    private String text(double value, String type) {
        if (data instanceof DiskData && type.contains("date")) {
            return new SimpleDateFormat("dd/MM/yyyy").format(new Date((long) value));
        }
        String text = data.getDictionary().getIdToString((int) value);
        if (text == null && HierarchyImplString.getWholeDictionary() != null) {
            text = HierarchyImplString.getWholeDictionary().getIdToString((int) value);
        }
        if (text == null) {
            throw new IllegalStateException("A value of the dataset is not in the dictionary");
        }
        return text;
    }

    private int valuesWithoutRule() {
        return withoutRule.values().stream().mapToInt(Set::size).sum();
    }

    private List<String> unchangedColumns() {
        List<String> columns = new ArrayList<>(data.getColNamesPosition().values());
        columns.removeAll(rules.keySet());
        return columns;
    }

    /** For the user, about the records anonymized until now. */
    public String message() {
        int values = valuesWithoutRule();
        List<String> columns = new ArrayList<>();
        withoutRule.forEach((column, texts) -> columns.add(column + ": " + texts.size()));
        return (values == 0 ? "Every value has a rule. "
                : (values == 1 ? "1 value" : values + " values") + " in "
                + (recordsWithoutRule == 1 ? "1 record" : recordsWithoutRule + " records")
                + (values == 1 ? " has" : " have") + " no rule and "
                + (values == 1 ? "was" : "were") + " replaced by " + NO_RULE + " ("
                + String.join(", ", columns) + "). ")
                + (unchangedColumns().isEmpty() ? ""
                : "Columns without rules are not changed: " + String.join(", ", unchangedColumns()) + ". ")
                + "The result has not been checked for k-anonymity: groups smaller than k are possible, and records "
                + "that were suppressed when the rules were made are not removed.";
    }

    /** The same for scripts, in ASCII: it is the value of a response header. */
    public String report() {
        Map<String, Integer> columns = new LinkedHashMap<>();
        withoutRule.forEach((column, texts) -> columns.put(column, texts.size()));
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("valuesWithoutRule", valuesWithoutRule());
        report.put("recordsWithoutRule", recordsWithoutRule);
        report.put("columns", columns);
        report.put("unchangedColumns", unchangedColumns());
        report.put("checkedForK", false);
        StringBuilder ascii = new StringBuilder();
        for (char c : JSONObject.toJSONString(report).toCharArray()) {
            ascii.append(c >= ' ' && c < 127 ? String.valueOf(c) : String.format("\\u%04x", (int) c));
        }
        return ascii.toString();
    }
}
