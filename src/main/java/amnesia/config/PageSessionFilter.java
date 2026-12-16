package amnesia.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The page creates the session, before its scripts send requests. In a new window these run in
 * parallel: without a session each of them created its own, and what one had stored (a file that was
 * loaded, for example) was not in the one that remained.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10) // after the access check of LocalAccessFilter
public class PageSessionFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if ("GET".equals(request.getMethod()) && (path.endsWith("/") || path.endsWith(".html"))) {
            request.getSession();
        }
        chain.doFilter(request, response);
    }
}
