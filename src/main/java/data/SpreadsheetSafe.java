package data;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * An exported file for spreadsheets: a value that a spreadsheet would run as a formula ("=HYPERLINK(...)")
 * starts with an apostrophe, so that it is shown as text. Numbers do not change. Only on request: other
 * programs would read the apostrophe as a part of the value.
 */
public final class SpreadsheetSafe {

    private static final Pattern NUMBER = Pattern.compile("[+-]?(\\d+([.,]\\d*)?|[.,]\\d+)([eE][+-]?\\d+)?");

    private SpreadsheetSafe() {
    }

    public static String value(String value) {
        String start = value.stripLeading();
        boolean formula = !start.isEmpty() && "=+-@".indexOf(start.charAt(0)) >= 0 && !NUMBER.matcher(value.strip()).matches();
        boolean control = !value.isEmpty() && (value.charAt(0) == '\t' || value.charAt(0) == '\r');
        return formula || control ? "'" + value : value;
    }

    /** Line by line: the exported files have no quotes, and "," between the values. */
    public static void copy(InputStream in, OutputStream out) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        for (String line = reader.readLine(); line != null; line = reader.readLine()) {
            int from = 0;
            for (int to = line.indexOf(','); to >= 0; to = line.indexOf(',', from)) {
                writer.write(value(line.substring(from, to)));
                writer.write(',');
                from = to + 1;
            }
            writer.write(value(line.substring(from)));
            writer.write(System.lineSeparator());
        }
        writer.flush();
    }
}
