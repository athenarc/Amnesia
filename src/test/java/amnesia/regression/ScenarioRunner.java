package amnesia.regression;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs a {@link Scenario} against a running Amnesia (old WAR or new jar) and produces a
 * normalised text transcript: one block per step with the status code and the response body.
 *
 * <p>Normalisation replaces what legitimately differs between runs: the session id and the
 * absolute folder where the session's files are stored.</p>
 */
final class ScenarioRunner {

    private static final Pattern TOKEN_REF = Pattern.compile("\\$\\{([A-Za-z0-9_]+)}");

    private final String baseUrl;        // ends with '/'
    private final String accessToken;    // sent as X-Amnesia-Token (ignored by the old WAR)
    private final List<String> storageRoots;

    ScenarioRunner(String baseUrl, String accessToken, List<String> storageRoots) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
        this.accessToken = accessToken;
        this.storageRoots = storageRoots;
    }

    String run(Scenario scenario) {
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        HttpClient client = HttpClient.newBuilder()
                .cookieHandler(cookies)
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        Map<String, String> bodies = new HashMap<>();
        StringBuilder transcript = new StringBuilder();
        transcript.append("# scenario ").append(scenario.name).append('\n');

        for (Scenario.Step step : scenario.steps) {
            HttpResponse<byte[]> response = send(client, step, bodies);
            String body = new String(response.body(), StandardCharsets.UTF_8);
            bodies.put(step.name(), body.trim());

            String sessionId = sessionId(cookies);
            transcript.append("\n### ").append(step.name()).append("  ")
                    .append(step.method()).append(' ').append(step.path()).append('\n')
                    .append("status: ").append(response.statusCode()).append('\n')
                    .append(step.rowsInAnyOrder()
                            ? sortRows(normalise(response.statusCode(), body, sessionId))
                            : normalise(response.statusCode(), body, sessionId)).append('\n');
        }
        return transcript.toString();
    }

    private HttpResponse<byte[]> send(HttpClient client, Scenario.Step step, Map<String, String> bodies) {
        try {
            HttpRequest.Builder rb = HttpRequest.newBuilder()
                    .timeout(Duration.ofMinutes(5))
                    .header("X-Amnesia-Token", accessToken);

            if (step.isMultipart()) {
                String boundary = "----regression" + UUID.randomUUID().toString().replace("-", "");
                rb.uri(URI.create(baseUrl + step.path()))
                  .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                  .POST(HttpRequest.BodyPublishers.ofByteArray(multipart(step, boundary, bodies)));
            } else {
                String form = form(step.fields(), bodies);
                if ("GET".equals(step.method())) {
                    rb.uri(URI.create(baseUrl + step.path() + (form.isEmpty() ? "" : "?" + form))).GET();
                } else {
                    rb.uri(URI.create(baseUrl + step.path()))
                      .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                      .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8));
                }
            }
            return client.send(rb.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException("Step " + step.name() + " failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static String resolve(String value, Map<String, String> bodies) {
        Matcher m = TOKEN_REF.matcher(value);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String ref = bodies.get(m.group(1));
            if (ref == null) {
                throw new IllegalStateException("Unknown step reference " + m.group());
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(ref));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String form(List<Scenario.Field> fields, Map<String, String> bodies) {
        StringBuilder sb = new StringBuilder();
        for (Scenario.Field f : fields) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(URLEncoder.encode(f.name(), StandardCharsets.UTF_8)).append('=')
              .append(URLEncoder.encode(resolve(f.value(), bodies), StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private static byte[] multipart(Scenario.Step step, String boundary, Map<String, String> bodies)
            throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Scenario.Field f : step.fields()) {
            out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + f.name()
                    + "\"\r\n\r\n" + resolve(f.value(), bodies) + "\r\n").getBytes(StandardCharsets.UTF_8));
        }
        // "inline:..." or "inline:name.json:...": the content itself instead of a test resource.
        boolean inline = step.fileResource().startsWith("inline:");
        Matcher named = Pattern.compile("inline:(\\w+\\.(?:json|txt)):").matcher(step.fileResource());
        String content = named.lookingAt() ? step.fileResource().substring(named.end())
                : inline ? step.fileResource().substring("inline:".length()) : null;
        String fileName = named.lookingAt() ? named.group(1) : inline ? "data.csv"
                : step.fileResource().substring(step.fileResource().lastIndexOf('/') + 1);
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + step.fileField()
                + "\"; filename=\"" + fileName + "\"\r\nContent-Type: " + step.fileContentType()
                + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        try (InputStream in = inline
                ? new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8))
                : ScenarioRunner.class.getClassLoader().getResourceAsStream(step.fileResource())) {
            if (in == null) {
                throw new IOException("Missing test resource " + step.fileResource());
            }
            in.transferTo(out);
        }
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    /** Keeps the first (header) line, sorts the remaining lines. */
    private static String sortRows(String table) {
        String[] lines = table.split("\n", -1);
        if (lines.length <= 2) {
            return table;
        }
        String[] rows = java.util.Arrays.copyOfRange(lines, 1, lines.length);
        java.util.Arrays.sort(rows);
        return lines[0] + "\n" + String.join("\n", rows);
    }

    private static String sessionId(CookieManager cookies) {
        for (HttpCookie c : cookies.getCookieStore().getCookies()) {
            if ("JSESSIONID".equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }

    private String normalise(int status, String body, String sessionId) {
        String s = body.replace("\r\n", "\n");
        // Unhandled server errors: the old Tomcat printed an HTML page with a stack trace, the new
        // version returns a minimal JSON error on purpose. Only the fact that it failed is compared.
        String start = s.stripLeading().toLowerCase();
        if (status >= 500 && (start.startsWith("<!doctype html") || start.startsWith("<html")
                || (start.startsWith("{\"timestamp\"") && s.contains("\"status\":" + status)))) {
            return "<SERVER ERROR PAGE>";
        }
        for (String root : storageRoots) {
            for (String variant : new String[] {root, root.replace("\\", "\\\\"), root.replace('\\', '/')}) {
                s = s.replace(variant, "<ROOT>");
            }
        }
        if (sessionId != null) {
            s = s.replace(sessionId, "<SESSION>");
        }
        return s.stripTrailing();
    }
}
