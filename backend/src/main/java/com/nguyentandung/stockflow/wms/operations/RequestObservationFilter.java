package com.nguyentandung.stockflow.wms.operations;

import java.io.IOException;
import java.util.UUID;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Profile("prod")
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RequestObservationFilter extends OncePerRequestFilter {
    private static final Logger LOG = LoggerFactory.getLogger(RequestObservationFilter.class);
    @Override protected boolean shouldNotFilter(HttpServletRequest request) { return request.getLocalPort() == 9090; }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String supplied = request.getHeader("X-Request-ID");
        String id = supplied != null && supplied.matches("[a-f0-9]{32}") ? supplied : UUID.randomUUID().toString().replace("-", "");
        String path = request.getRequestURI();
        String category = path.startsWith("/api/v1/auth/browser/") ? "browser_auth"
                : path.startsWith("/api/v1/auth/") ? "authentication" : path.startsWith("/api/") ? "business" : "other";
        String method = request.getMethod().matches("GET|HEAD|POST|PUT|PATCH|DELETE|OPTIONS") ? request.getMethod() : "OTHER";
        long started = System.nanoTime();
        var previous = MDC.getCopyOfContextMap();
        MDC.put("ops.request_id", id); MDC.put("ops.method", method); MDC.put("ops.category", category);
        response.setHeader("X-Request-ID", id);
        boolean failed = false;
        try { chain.doFilter(request, response); }
        catch (IOException | ServletException | RuntimeException error) { failed = true; throw error; }
        finally {
            MDC.put("ops.status", Integer.toString(failed ? 500 : response.getStatus()));
            MDC.put("ops.duration_ms", Long.toString((System.nanoTime() - started) / 1_000_000));
            LOG.info("request_completed");
            if (previous == null) MDC.clear(); else MDC.setContextMap(previous);
        }
    }
}
