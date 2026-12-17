package com.intrestflow.security;

import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    public record Login(@NotBlank String username, @NotBlank String password) {}
    private final AuthenticationManager am; private final JwtService jwt;
    public AuthController(AuthenticationManager am, JwtService jwt) { this.am = am; this.jwt = jwt; }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Login body) {
        try {
            var auth = am.authenticate(new UsernamePasswordAuthenticationToken(body.username(), body.password()));
            List<String> roles = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                    .map(a -> a.replaceFirst("^ROLE_", "")).toList();
            return Map.of("token", jwt.create(auth.getName(), roles), "username", auth.getName(), "roles", roles);
        } catch (BadCredentialsException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong username or password");
        }
    }
}
