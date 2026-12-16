package amnesia.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Security wiring.
 *
 * <ul>
 *   <li>All editions: standard response headers (no MIME sniffing, no framing by other sites,
 *       no referrer leaks).</li>
 *   <li>Desktop editions ({@code amnesia.security.local-only=true}): {@link LocalAccessFilter} with a
 *       per-launch token. The launcher passes the token in the AMNESIA_SECURITY_TOKEN environment
 *       variable; if none is given, a random one is generated and the address is printed.</li>
 * </ul>
 */
@Configuration
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    public OncePerRequestFilter securityHeadersFilter() {
        return new HeadersFilter();
    }

    @Configuration
    @ConditionalOnProperty(name = "amnesia.security.local-only", havingValue = "true")
    static class LocalOnly {

        private final String token;
        private final boolean generated;
        private final Environment env;

        LocalOnly(@Value("${amnesia.security.token:}") String configured, Environment env) {
            this.env = env;
            if (configured == null || configured.isBlank()) {
                byte[] bytes = new byte[32];
                new SecureRandom().nextBytes(bytes);
                this.token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
                this.generated = true;
            } else {
                this.token = configured.trim();
                this.generated = false;
            }
        }

        @Bean
        public LocalAccessFilter localAccessFilter() {
            return new LocalAccessFilter(token);
        }

        @EventListener(ApplicationReadyEvent.class)
        public void printAddress() {
            String port = env.getProperty("local.server.port", env.getProperty("server.port", "8181"));
            String address = "http://127.0.0.1:" + port + "/";
            // The launcher reads this line; it is printed to the console only.
            System.out.println("AMNESIA_READY " + address);
            if (generated) {
                System.out.println("Amnesia is running. Open this address in your browser: "
                        + address + "?token=" + token);
            }
            log.info("Amnesia is listening on {} (this computer only)", address);
        }
    }

    /** Headers added to every response. */
    static class HeadersFilter extends OncePerRequestFilter implements Ordered {
        @Override
        public int getOrder() {
            return Ordered.HIGHEST_PRECEDENCE;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("X-Frame-Options", "SAMEORIGIN");
            response.setHeader("Referrer-Policy", "no-referrer");
            response.setHeader("Cross-Origin-Opener-Policy", "same-origin");
            response.setHeader("Cross-Origin-Resource-Policy", "same-origin");
            chain.doFilter(request, response);
        }
    }
}
