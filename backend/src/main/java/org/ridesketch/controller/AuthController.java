package org.ridesketch.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ridesketch.common.Result;
import org.ridesketch.domain.User;
import org.ridesketch.dto.AuthPayload;
import org.ridesketch.dto.LoginRequest;
import org.ridesketch.dto.RegisterRequest;
import org.ridesketch.security.LoginPrincipal;
import org.ridesketch.service.AuthService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v2/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    public Result<Map<String, Object>> register(@Valid @RequestBody RegisterRequest req) {
        User user = authService.register(req);
        return Result.ok(toSafeMap(user));
    }

    @PostMapping("/login")
    public Result<AuthPayload> login(@Valid @RequestBody LoginRequest req) {
        return Result.ok(authService.login(req));
    }

    @GetMapping("/me")
    public Result<Map<String, Object>> me(Authentication authentication) {
        LoginPrincipal principal = (LoginPrincipal) authentication.getPrincipal();
        return Result.ok(toSafeMap(authService.me(principal.userId())));
    }

    private Map<String, Object> toSafeMap(User user) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", user.getId());
        m.put("username", user.getUsername());
        m.put("email", user.getEmail());
        m.put("nickname", user.getNickname());
        m.put("avatar", user.getAvatar());
        return m;
    }
}
