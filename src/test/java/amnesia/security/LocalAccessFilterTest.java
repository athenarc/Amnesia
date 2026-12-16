package amnesia.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class LocalAccessFilterTest {

    private static final String TOKEN = "test-token-0123456789abcdef";
    private final LocalAccessFilter filter = new LocalAccessFilter(TOKEN);

    private static MockHttpServletRequest request(String method, String uri) {
        MockHttpServletRequest r = new MockHttpServletRequest(method, uri);
        r.setServerName("127.0.0.1");
        r.setServerPort(8181);
        r.addHeader("Host", "127.0.0.1:8181");
        return r;
    }

    /** Runs the filter; returns the response, and whether the request reached the application. */
    private record Result(MockHttpServletResponse response, boolean passed) {
    }

    private Result run(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return new Result(response, chain.getRequest() != null);
    }

    @Test
    void requestWithoutTokenIsRefused() throws Exception {
        Result r = run(request("GET", "/index.html"));
        assertFalse(r.passed());
        assertEquals(403, r.response().getStatus());
    }

    @Test
    void wrongTokenIsRefused() throws Exception {
        MockHttpServletRequest req = request("POST", "/action/upload");
        req.addHeader(LocalAccessFilter.HEADER, "test-token-0123456789abcdeX");
        assertFalse(run(req).passed());
    }

    @Test
    void tokenInHeaderIsAccepted() throws Exception {
        MockHttpServletRequest req = request("POST", "/action/upload");
        req.addHeader(LocalAccessFilter.HEADER, TOKEN);
        assertTrue(run(req).passed());
    }

    @Test
    void tokenInCookieIsAccepted() throws Exception {
        MockHttpServletRequest req = request("POST", "/action/getdataset");
        req.setCookies(new Cookie(LocalAccessFilter.COOKIE, TOKEN));
        assertTrue(run(req).passed());
    }

    @Test
    void tokenInAddressSetsCookieAndRemovesTokenFromAddress() throws Exception {
        MockHttpServletRequest req = request("GET", "/index.html");
        req.setQueryString("lang=el&token=" + TOKEN);
        Result r = run(req);
        assertFalse(r.passed(), "should redirect first");
        assertEquals(303, r.response().getStatus());
        assertEquals("/index.html?lang=el", r.response().getHeader("Location"));
        String cookie = r.response().getHeader("Set-Cookie");
        assertNotNull(cookie);
        assertTrue(cookie.startsWith(LocalAccessFilter.COOKIE + "=" + TOKEN));
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("SameSite=Strict"));
    }

    @Test
    void foreignHostNameIsRefusedEvenWithToken() throws Exception {
        // DNS rebinding: a web site whose name now points to 127.0.0.1.
        MockHttpServletRequest req = request("POST", "/action/upload");
        req.removeHeader("Host");
        req.addHeader("Host", "attacker.example:8181");
        req.addHeader(LocalAccessFilter.HEADER, TOKEN);
        assertFalse(run(req).passed());
    }

    @Test
    void localHostNamesAreAccepted() {
        assertTrue(LocalAccessFilter.isLocalHost("127.0.0.1:8181"));
        assertTrue(LocalAccessFilter.isLocalHost("localhost:8181"));
        assertTrue(LocalAccessFilter.isLocalHost("LOCALHOST"));
        assertTrue(LocalAccessFilter.isLocalHost("[::1]:8181"));
        assertFalse(LocalAccessFilter.isLocalHost("127.0.0.1.attacker.example"));
        assertFalse(LocalAccessFilter.isLocalHost("192.168.1.10:8181"));
        assertFalse(LocalAccessFilter.isLocalHost(null));
    }

    @Test
    void requestsFromOtherWebSitesAreRefused() throws Exception {
        MockHttpServletRequest req = request("POST", "/action/upload");
        req.addHeader("Origin", "https://attacker.example");
        req.addHeader(LocalAccessFilter.HEADER, TOKEN);
        assertFalse(run(req).passed());

        MockHttpServletRequest otherPort = request("POST", "/action/upload");
        otherPort.addHeader("Origin", "http://127.0.0.1:9999");
        otherPort.addHeader(LocalAccessFilter.HEADER, TOKEN);
        assertFalse(run(otherPort).passed());

        MockHttpServletRequest fetchMeta = request("POST", "/action/upload");
        fetchMeta.addHeader("Sec-Fetch-Site", "cross-site");
        fetchMeta.setCookies(new Cookie(LocalAccessFilter.COOKIE, TOKEN));
        assertFalse(run(fetchMeta).passed());
    }

    @Test
    void sameOriginRequestsAreAccepted() throws Exception {
        MockHttpServletRequest req = request("POST", "/action/upload");
        req.addHeader("Origin", "http://127.0.0.1:8181");
        req.addHeader("Sec-Fetch-Site", "same-origin");
        req.setCookies(new Cookie(LocalAccessFilter.COOKIE, TOKEN));
        assertTrue(run(req).passed());
    }

    @Test
    void weakOrUnsafeTokensAreRejectedAtStart() {
        assertThrows(IllegalArgumentException.class, () -> new LocalAccessFilter("short"));
        assertThrows(IllegalArgumentException.class, () -> new LocalAccessFilter("has;semicolon-0123456789"));
        assertThrows(IllegalArgumentException.class, () -> new LocalAccessFilter(null));
    }

    @Test
    void refusalDoesNotRevealAnything() throws Exception {
        Result r = run(request("GET", "/action/getdataset"));
        assertEquals("text/plain;charset=UTF-8", r.response().getContentType());
        assertNull(r.response().getHeader("Set-Cookie"));
    }
}
