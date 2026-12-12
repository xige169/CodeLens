package com.aijudge.auth;

import com.aijudge.user.*;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final UserMapper users;
    private final BCryptPasswordEncoder encoder;
    private final HttpSessionSecurityContextRepository sessions;
    private final HttpSessionCsrfTokenRepository tokens;

    public AuthController(UserMapper users, BCryptPasswordEncoder encoder, HttpSessionSecurityContextRepository sessions,
                          HttpSessionCsrfTokenRepository tokens) {
        this.users = users;
        this.encoder = encoder;
        this.sessions = sessions;
        this.tokens = tokens;
    }

    public record Credentials(@NotBlank @Size(max=64) String username, @NotBlank @Size(min=8,max=72) String password) {
        @AssertTrue
        public boolean isValidLength() {
            return password != null && password.getBytes(StandardCharsets.UTF_8).length <= 72;
        }
    }

    @GetMapping("/csrf")
    public CsrfToken csrf(@io.swagger.v3.oas.annotations.Parameter(hidden=true) CsrfToken token) { return token; }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public void register(@Valid @RequestBody Credentials data) {
        users.create(data.username().strip(), encoder.encode(data.password()), "STUDENT");
    }

    @PostMapping("/login")
    public User login(@Valid @RequestBody Credentials data, HttpServletRequest req, HttpServletResponse res) {
        User u = users.byName(data.username().strip());
        if (u == null || !u.enabled() || !encoder.matches(data.password(), u.passwordHash()))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
        req.getSession();
        req.changeSessionId();
        tokens.saveToken(null,req,res);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                u, null, List.of(new SimpleGrantedAuthority("ROLE_" + u.role()))));
        SecurityContextHolder.setContext(context);
        sessions.saveContext(context,req,res);
        return u;
    }

    @GetMapping("/me")
    public User me(@AuthenticationPrincipal User user) { return user; }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        request.getSession().invalidate();
    }
}
