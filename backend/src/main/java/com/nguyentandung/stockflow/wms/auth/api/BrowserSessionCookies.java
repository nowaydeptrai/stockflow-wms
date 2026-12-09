package com.nguyentandung.stockflow.wms.auth.api;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class BrowserSessionCookies {
    static final String PATH = "/api/v1/auth/browser";
    static final String CSRF_HEADER = "X-StockFlow-CSRF";
    private static final String REFRESH = "__Secure-StockFlowRefresh";
    private static final String CSRF = "__Secure-StockFlowCSRF";
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private final SecureRandom random = new SecureRandom();
    private final String origin;

    BrowserSessionCookies(@Value("${stockflow.security.browser-origin:}") String origin) {
        this.origin = origin;
        if (!origin.isEmpty()) {
            URI uri = URI.create(origin);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null
                    || !origin.equals("https://" + uri.getRawAuthority()) || uri.getRawUserInfo() != null) {
                throw new IllegalArgumentException("Browser authentication requires an exact HTTPS origin");
            }
        }
    }

    String issueCsrf(HttpServletRequest request, HttpServletResponse response) {
        noStore(response);
        var origins = Collections.list(request.getHeaders(HttpHeaders.ORIGIN));
        if (origin.isEmpty() || !sameOriginFetch(request)
                || (!origins.isEmpty() && !origins.equals(List.of(origin)))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        String nonce = read(request, CSRF);
        if (nonce == null) {
            byte[] bytes = new byte[32];
            random.nextBytes(bytes);
            nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        }
        write(response, CSRF, nonce, Duration.ofMinutes(10));
        return nonce;
    }

    void verifyCsrf(HttpServletRequest request, HttpServletResponse response) {
        noStore(response);
        var proofs = Collections.list(request.getHeaders(CSRF_HEADER));
        String header = proofs.size() == 1 ? proofs.getFirst() : null;
        String nonce = read(request, CSRF);
        if (origin.isEmpty() || !Collections.list(request.getHeaders(HttpHeaders.ORIGIN)).equals(List.of(origin))
                || !sameOriginFetch(request)
                || header == null || !TOKEN.matcher(header).matches() || nonce == null
                || !MessageDigest.isEqual(header.getBytes(StandardCharsets.US_ASCII),
                        nonce.getBytes(StandardCharsets.US_ASCII))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    String refreshToken(HttpServletRequest request) {
        return read(request, REFRESH);
    }

    String requireRefreshToken(HttpServletRequest request) {
        String token = refreshToken(request);
        if (token == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return token;
    }

    void writeRefresh(HttpServletResponse response, String token, Duration lifetime) {
        write(response, REFRESH, token, lifetime.isNegative() ? Duration.ZERO : lifetime);
    }

    void clear(HttpServletResponse response) {
        write(response, REFRESH, "", Duration.ZERO);
        write(response, CSRF, "", Duration.ZERO);
    }

    private boolean sameOriginFetch(HttpServletRequest request) {
        return Collections.list(request.getHeaders("Sec-Fetch-Site")).equals(List.of("same-origin"));
    }

    private String read(HttpServletRequest request, String name) {
        String value = null;
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (name.equals(cookie.getName())) {
                    if (value != null || !TOKEN.matcher(cookie.getValue()).matches()) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
                    }
                    value = cookie.getValue();
                }
            }
        }
        return value;
    }

    private void write(HttpServletResponse response, String name, String value, Duration maxAge) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(name, value)
                .secure(true).httpOnly(true).sameSite("Strict").path(PATH).maxAge(maxAge).build().toString());
    }

    private void noStore(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    }
}
