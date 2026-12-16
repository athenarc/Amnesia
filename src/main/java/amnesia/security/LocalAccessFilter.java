package amnesia.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Set;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Lock-down for the desktop editions, where the back end runs on the user's own computer.
 *
 * <p>Every request must:</p>
 * <ol>
 *   <li>be addressed to this computer by name ({@code Host} is 127.0.0.1, localhost or [::1}) — this
 *       blocks "DNS rebinding", where a web site makes its own address point to 127.0.0.1;</li>
 *   <li>not come from another web site ({@code Origin} / {@code Sec-Fetch-Site}) — blocks pages open in
 *       the user's browser from sending requests to Amnesia (CSRF);</li>
 *   <li>carry the per-launch secret token — blocks other programs and other users of the computer.</li>
 * </ol>
 *
 * <p>The token can be presented as the {@code X-Amnesia-Token} header (scripts / REST API), or as a
 * cookie. The window opens {@code /?token=...} once; the filter then sets the cookie
 * (HttpOnly, SameSite=Strict) and redirects to the same page without the token in the address.</p>
 */
public class LocalAccessFilter extends OncePerRequestFilter implements Ordered {

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10; // before anything else touches the request
    }

    public static final String COOKIE = "AMNESIA_TOKEN";
    public static final String HEADER = "X-Amnesia-Token";
    public static final String PARAM = "token";

    private static final Set<String> LOCAL_HOSTS = Set.of("127.0.0.1", "localhost", "[::1]", "::1");

    private final byte[] token;

    public LocalAccessFilter(String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{16,}")) {
            throw new IllegalArgumentException(
                    "The access token must be at least 16 characters of A-Z, a-z, 0-9, '-' or '_'");
        }
        this.token = token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        if (!isLocalHost(request.getHeader("Host"))) {
            deny(response, "Requests must be addressed to this computer (127.0.0.1).");
            return;
        }
        if (isCrossSite(request)) {
            deny(response, "Requests from other web sites are not allowed.");
            return;
        }

        String fromQuery = tokenFromQuery(request.getQueryString());
        if (fromQuery != null && matches(fromQuery)) {
            setCookie(response, fromQuery, request.isSecure());
            if ("GET".equals(request.getMethod())) {
                // Drop the token from the address bar / history.
                String rest = withoutToken(request.getQueryString());
                response.setStatus(HttpServletResponse.SC_SEE_OTHER);
                response.setHeader("Location", request.getRequestURI() + (rest.isEmpty() ? "" : "?" + rest));
                response.setHeader("Cache-Control", "no-store");
                return;
            }
            chain.doFilter(request, response);
            return;
        }

        if (matches(request.getHeader(HEADER)) || matches(cookieValue(request))) {
            chain.doFilter(request, response);
            return;
        }

        deny(response, "This Amnesia window is not authorized. Please start Amnesia from its icon.");
    }

    static boolean isLocalHost(String hostHeader) {
        if (hostHeader == null || hostHeader.isBlank()) {
            return false;
        }
        String host = hostHeader.trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("[")) {               // [::1]:8181
            int end = host.indexOf(']');
            if (end < 0) {
                return false;
            }
            host = host.substring(0, end + 1);
        } else {
            int colon = host.lastIndexOf(':');
            if (colon >= 0) {
                host = host.substring(0, colon);
            }
        }
        return LOCAL_HOSTS.contains(host);
    }

    private static boolean isCrossSite(HttpServletRequest request) {
        String fetchSite = request.getHeader("Sec-Fetch-Site");
        if ("cross-site".equalsIgnoreCase(fetchSite)) {
            return true;
        }
        String origin = request.getHeader("Origin");
        if (origin == null || origin.isBlank() || "null".equals(origin)) {
            // "null" origins carry no cookie for us (SameSite=Strict), so the token check still applies.
            return false;
        }
        try {
            URI uri = URI.create(origin);
            String originHost = uri.getHost();
            if (originHost == null || !LOCAL_HOSTS.contains(originHost.toLowerCase(Locale.ROOT))) {
                return true;
            }
            int originPort = uri.getPort() == -1 ? ("https".equals(uri.getScheme()) ? 443 : 80) : uri.getPort();
            return originPort != request.getServerPort();
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private boolean matches(String candidate) {
        return candidate != null
                && MessageDigest.isEqual(token, candidate.getBytes(StandardCharsets.UTF_8));
    }

    private static String cookieValue(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie c : cookies) {
            if (COOKIE.equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }

    private static String tokenFromQuery(String query) {
        if (query == null) {
            return null;
        }
        for (String part : query.split("&")) {
            if (part.startsWith(PARAM + "=")) {
                return URLDecoder.decode(part.substring(PARAM.length() + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static String withoutToken(String query) {
        StringBuilder sb = new StringBuilder();
        for (String part : query.split("&")) {
            if (!part.startsWith(PARAM + "=") && !part.isEmpty()) {
                if (sb.length() > 0) {
                    sb.append('&');
                }
                sb.append(part);
            }
        }
        return sb.toString();
    }

    private static void setCookie(HttpServletResponse response, String value, boolean secure) {
        // Set-Cookie written by hand to include SameSite (not supported by the Cookie API).
        response.addHeader("Set-Cookie", COOKIE + "=" + value
                + "; Path=/; HttpOnly; SameSite=Strict" + (secure ? "; Secure" : ""));
    }

    private static void deny(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(message);
    }
}
