package com.nguyentandung.stockflow.wms.auth.application;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class AuthenticationRejected extends ResponseStatusException {
    AuthenticationRejected() {
        super(HttpStatus.UNAUTHORIZED);
    }

    @Override
    public HttpHeaders getHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        return headers;
    }
}
