package amnesia.regression;

import java.util.ArrayList;
import java.util.List;

/**
 * A fixed sequence of HTTP calls against Amnesia. Field values may refer to the (trimmed) body of
 * an earlier step with {@code ${stepName}}.
 */
final class Scenario {

    record Field(String name, String value) {
    }

    record Step(String name, String method, String path, List<Field> fields,
                String fileField, String fileResource, String fileContentType, boolean rowsInAnyOrder) {

        boolean isMultipart() {
            return fileField != null;
        }

        Step withRowsInAnyOrder() {
            return new Step(name, method, path, fields, fileField, fileResource, fileContentType, true);
        }
    }

    final String name;
    final List<Step> steps = new ArrayList<>();

    Scenario(String name) {
        this.name = name;
    }

    Scenario get(String stepName, String path, String... nameValuePairs) {
        steps.add(new Step(stepName, "GET", path, fields(nameValuePairs), null, null, null, false));
        return this;
    }

    Scenario post(String stepName, String path, String... nameValuePairs) {
        steps.add(new Step(stepName, "POST", path, fields(nameValuePairs), null, null, null, false));
        return this;
    }

    Scenario upload(String stepName, String path, String fileField, String resource, String contentType,
                    String... nameValuePairs) {
        steps.add(new Step(stepName, "POST", path, fields(nameValuePairs), fileField, resource, contentType, false));
        return this;
    }

    /**
     * Marks the previous step's body as a table whose rows come in random order: Amnesia shuffles
     * the rows of every anonymized export on purpose, so that row order cannot be used to link
     * them back to the original records. The header line stays first; the rows are compared sorted.
     */
    Scenario rowsInAnyOrder() {
        steps.set(steps.size() - 1, steps.get(steps.size() - 1).withRowsInAnyOrder());
        return this;
    }

    private static List<Field> fields(String... nv) {
        if (nv.length % 2 != 0) {
            throw new IllegalArgumentException("name/value pairs expected");
        }
        List<Field> list = new ArrayList<>();
        for (int i = 0; i < nv.length; i += 2) {
            list.add(new Field(nv[i], nv[i + 1]));
        }
        return list;
    }
}
