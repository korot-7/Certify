package ru.certify.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.security.AuthUser;
import ru.certify.security.CurrentUser;

import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final String WEB_CLIENT = "web";
    private static final String REFRESH_COOKIE = "certify_refresh";

    private final AuthService auth;
    private final SessionService sessions;

    public AuthController(AuthService auth, SessionService sessions) {
        this.auth = auth;
        this.sessions = sessions;
    }

    public record RegisterRequest(@NotBlank String email, @NotBlank String password, @NotNull Boolean acceptTerms,
                                  String referralCode) {
    }

    public record EmailVerifyRequest(@NotBlank String email, @NotBlank String code, String deviceName) {
    }

    public record EmailRequest(@NotBlank String email) {
    }

    public record LoginRequest(@NotBlank String email, @NotBlank String password, String deviceName, String totpCode) {
    }

    public record RefreshRequest(String refreshToken) {
    }

    public record ResetRequest(@NotBlank String email, @NotBlank String code, @NotBlank String newPassword) {
    }

    public record PhoneRequest(@NotBlank String phone) {
    }

    public record PhoneVerifyRequest(@NotBlank String phone, @NotBlank String code) {
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthService.RegisterResult register(@Valid @RequestBody RegisterRequest r) {
        return auth.register(r.email(), r.password(), r.acceptTerms(), r.referralCode());
    }

    @PostMapping("/email/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void resend(@Valid @RequestBody EmailRequest r) {
        auth.resendEmailCode(r.email());
    }

    @PostMapping("/email/verify")
    public SessionService.Tokens verifyEmail(@Valid @RequestBody EmailVerifyRequest r,
                                             @RequestHeader(value = "X-Certify-Client", required = false) String client,
                                             HttpServletRequest request, HttpServletResponse response) {
        return deliver(auth.verifyEmail(r.email(), r.code(), r.deviceName()), client, request, response);
    }

    @PostMapping("/login")
    public SessionService.Tokens login(@Valid @RequestBody LoginRequest r,
                                       @RequestHeader(value = "X-Certify-Client", required = false) String client,
                                       HttpServletRequest request, HttpServletResponse response) {
        return deliver(auth.login(r.email(), r.password(), r.deviceName(), r.totpCode()), client, request, response);
    }

    @PostMapping("/refresh")
    public SessionService.Tokens refresh(@RequestBody(required = false) RefreshRequest r,
                                         @CookieValue(value = REFRESH_COOKIE, required = false) String cookie,
                                         @RequestHeader(value = "X-Certify-Client", required = false) String client,
                                         HttpServletRequest request, HttpServletResponse response) {
        String token = r != null && r.refreshToken() != null ? r.refreshToken() : cookie;
        return deliver(sessions.rotate(token), client, request, response);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        AuthUser user = CurrentUser.get();
        sessions.revoke(user.id(), user.sessionId());
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, clearCookie(request).toString()).build();
    }

    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(HttpServletRequest request) {
        sessions.revokeAll(CurrentUser.get().id());
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, clearCookie(request).toString()).build();
    }

    @PostMapping("/password/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void forgot(@Valid @RequestBody EmailRequest r) {
        auth.forgotPassword(r.email());
    }

    @PostMapping("/password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@Valid @RequestBody ResetRequest r) {
        auth.resetPassword(r.email(), r.code(), r.newPassword());
    }

    @PostMapping("/phone/send-code")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, Integer> sendPhoneCode(@Valid @RequestBody PhoneRequest r) {
        return Map.of("resend_after_sec", auth.sendPhoneCode(CurrentUser.get().id(), r.phone()));
    }

    @PostMapping("/phone/verify")
    public SessionService.Tokens verifyPhone(@Valid @RequestBody PhoneVerifyRequest r,
                                             @RequestHeader(value = "X-Certify-Client", required = false) String client,
                                             HttpServletRequest request, HttpServletResponse response) {
        AuthUser user = CurrentUser.get();
        return deliver(auth.verifyPhone(user.id(), user.sessionId(), r.phone(), r.code()), client, request, response);
    }

    private SessionService.Tokens deliver(SessionService.Tokens tokens, String client, HttpServletRequest request,
                                          HttpServletResponse response) {
        if (!WEB_CLIENT.equals(client)) {
            return tokens;
        }
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE, tokens.refreshToken())
                .httpOnly(true)
                .secure(request.isSecure())
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(Duration.ofSeconds(tokens.refreshExpiresIn()))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return new SessionService.Tokens(tokens.accessToken(), tokens.accessExpiresIn(), null, tokens.refreshExpiresIn());
    }

    private ResponseCookie clearCookie(HttpServletRequest request) {
        return ResponseCookie.from(REFRESH_COOKIE, "").httpOnly(true).secure(request.isSecure()).sameSite("Strict")
                .path("/api/v1/auth").maxAge(0).build();
    }
}
