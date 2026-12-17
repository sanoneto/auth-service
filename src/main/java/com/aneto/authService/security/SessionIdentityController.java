package com.aneto.authService.security;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SessionIdentityController {
    @GetMapping("/internal/session/identity")
    ResponseEntity<Void> identity(Authentication actor) {
        if (actor == null || !actor.isAuthenticated()
                || !(actor.getDetails() instanceof JwtAuthenticationFilter.VerifiedSession verified)
                || actor.getAuthorities().size() != 1) return ResponseEntity.status(401).build();
        return ResponseEntity.noContent().header("Cache-Control", "no-store")
                .header("X-Account-Id", verified.accountId().toString())
                .header("X-Account-Authority", actor.getAuthorities().iterator().next().getAuthority())
                .build();
    }
}
