package com.simaomonteiro.internshiplogbook.auth;

import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
class AuthController {

    record NewLinkResponse(String message) {
    }

    // o mesmo corpo aconteca o que acontecer, para a resposta nao revelar se o token corresponde a um link
    static final NewLinkResponse NEW_LINK_RESPONSE =
            new NewLinkResponse("Se o link for válido, vai receber um link novo no email registado.");

    private final LoginService loginService;
    private final RefreshTokenService refreshTokenService;
    private final TutorLinkService tutorLinkService;

    AuthController(LoginService loginService, RefreshTokenService refreshTokenService,
                   TutorLinkService tutorLinkService) {
        this.loginService = loginService;
        this.refreshTokenService = refreshTokenService;
        this.tutorLinkService = tutorLinkService;
    }

    @PostMapping("/intern/login")
    ResponseEntity<LoginResponse> internLogin(@Valid @RequestBody LoginRequest request) {
        return withRefreshCookie(loginService.login(Role.INTERN, request.email(), request.password()));
    }

    @PostMapping("/supervisor/login")
    ResponseEntity<LoginResponse> supervisorLogin(@Valid @RequestBody LoginRequest request) {
        return withRefreshCookie(loginService.login(Role.SUPERVISOR, request.email(), request.password()));
    }

    @PostMapping("/refresh")
    ResponseEntity<LoginResponse> refresh(
            @CookieValue(name = RefreshTokenCookie.NAME, required = false) String refreshToken) {
        if (refreshToken == null || refreshToken.isEmpty()) {
            throw new InvalidRefreshTokenException();
        }
        return refreshTokenService.rotate(refreshToken)
                .map(this::withRefreshCookie)
                .orElseThrow(InvalidRefreshTokenException::new);
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(@CookieValue(name = RefreshTokenCookie.NAME, required = false) String refreshToken) {
        if (refreshToken != null && !refreshToken.isEmpty()) {
            refreshTokenService.revoke(refreshToken);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, RefreshTokenCookie.cleared().toString())
                .build();
    }

    @PostMapping("/tutor/session")
    LoginResponse tutorSession(@RequestBody TutorLinkRequest request) {
        if (!request.hasToken()) {
            throw new InvalidTutorLinkException();
        }
        return tutorLinkService.openSession(request.token()).orElseThrow(InvalidTutorLinkException::new);
    }

    @PostMapping("/tutor/new-link")
    @ResponseStatus(HttpStatus.ACCEPTED)
    NewLinkResponse newTutorLink(@RequestBody TutorLinkRequest request) {
        if (request.hasToken()) {
            tutorLinkService.requestNewLink(request.token());
        }
        return NEW_LINK_RESPONSE;
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    ProblemDetail invalidCredentials(InvalidCredentialsException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, exception.getMessage());
    }

    @ExceptionHandler(InvalidRefreshTokenException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    ProblemDetail invalidRefreshToken(InvalidRefreshTokenException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, exception.getMessage());
    }

    @ExceptionHandler(InvalidTutorLinkException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    ProblemDetail invalidTutorLink(InvalidTutorLinkException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, exception.getMessage());
    }

    private ResponseEntity<LoginResponse> withRefreshCookie(IssuedSession session) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, RefreshTokenCookie.of(session.refreshToken()).toString())
                .body(session.accessToken());
    }
}
