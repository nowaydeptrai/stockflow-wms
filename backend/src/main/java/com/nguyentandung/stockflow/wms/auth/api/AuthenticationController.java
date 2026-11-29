package com.nguyentandung.stockflow.wms.auth.api;

import com.nguyentandung.stockflow.wms.auth.application.AuthenticationRateLimiter;
import com.nguyentandung.stockflow.wms.auth.application.AuthenticationService;
import com.nguyentandung.stockflow.wms.auth.application.CurrentUserResponse;
import com.nguyentandung.stockflow.wms.auth.application.LoginResponse;
import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
class AuthenticationController {
    private static final Pattern REFRESH_TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private final AuthenticationService authentication;
    private final AuthenticationRateLimiter limiter;

    AuthenticationController(AuthenticationService authentication, AuthenticationRateLimiter limiter) {
        this.authentication = authentication;
        this.limiter = limiter;
    }

    @PostMapping("/login")
    ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        limiter.checkLogin(http.getRemoteAddr());
        requirePasswordInput(request.password());
        return ApiResponse.success("Authenticated", authentication.login(request.username(), request.password()));
    }

    @PostMapping("/refresh")
    ApiResponse<LoginResponse> refresh(@RequestBody RefreshTokenRequest request, HttpServletRequest http) {
        limiter.checkRefresh(http.getRemoteAddr());
        if (request.refreshToken() == null || !REFRESH_TOKEN.matcher(request.refreshToken()).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return ApiResponse.success("Session refreshed", authentication.refresh(request.refreshToken()));
    }

    @PostMapping("/logout")
    ApiResponse<Void> logout(@AuthenticationPrincipal SessionPrincipal principal) {
        authentication.logout(principal);
        return ApiResponse.success("Session revoked", null);
    }

    @PostMapping("/logout-all")
    ApiResponse<Void> logoutAll(@AuthenticationPrincipal SessionPrincipal principal) {
        authentication.logoutAll(principal);
        return ApiResponse.success("Sessions revoked", null);
    }

    @GetMapping("/me")
    ApiResponse<CurrentUserResponse> me(@AuthenticationPrincipal SessionPrincipal principal) {
        return ApiResponse.success("Authenticated user", authentication.me(principal));
    }

    @PostMapping("/change-password")
    ApiResponse<Void> changePassword(@AuthenticationPrincipal SessionPrincipal principal,
            @RequestBody ChangePasswordRequest request) {
        requirePasswordInput(request.currentPassword());
        requirePasswordInput(request.newPassword());
        authentication.changePassword(principal, request.currentPassword(), request.newPassword());
        return ApiResponse.success("Password changed", null);
    }

    private void requirePasswordInput(String password) {
        if (password == null || password.isEmpty() || password.length() > 256) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    record LoginRequest(@NotBlank @Size(max = 80) String username, String password) {
        @Override
        public String toString() {
            return "LoginRequest[credentials redacted]";
        }
    }

    record RefreshTokenRequest(String refreshToken) {
        @Override
        public String toString() {
            return "RefreshTokenRequest[credentials redacted]";
        }
    }

    record ChangePasswordRequest(String currentPassword, String newPassword) {
        @Override
        public String toString() {
            return "ChangePasswordRequest[credentials redacted]";
        }
    }
}
