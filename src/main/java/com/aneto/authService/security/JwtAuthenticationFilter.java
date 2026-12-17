package com.aneto.authService.security;

import com.aneto.authService.service.JwtTokenService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtTokenUtil jwtTokenUtil;
    private final JwtTokenService sessions;

    public record VerifiedSession(UUID accountId, UUID sessionId) {}

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            SecurityContextHolder.clearContext();
            try {
                authenticate(header.substring(7));
            } catch (JwtException | IllegalArgumentException invalid) {
                // Invalid sessions leave the request anonymous.
            } catch (DataAccessException unavailable) {
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private void authenticate(String bearer) {
        var claims = jwtTokenUtil.extractClaim(bearer, value -> value);
        if (claims.getExpiration() == null || claims.getSubject() == null || claims.getSubject().isBlank()
                || !(claims.get("roles") instanceof List<?> roles)) return;

        var session = sessions.validateToken(bearer).orElse(null);
        if (session == null) return;
        var account = session.getUsers();
        if (account.getPublicId() == null || !account.isEnabled() || account.getRole() == null) return;
        String publicId = claims.get("userPublicId", String.class);
        if (claims.containsKey("userPublicId")
                && !account.getPublicId().toString().equalsIgnoreCase(publicId)) return;

        String authorizedRole = "ROLE_" + account.getRole().name();
        boolean matchesRole = roles.stream().filter(String.class::isInstance).map(String.class::cast)
                .map(role -> role.trim().toUpperCase(Locale.ROOT))
                .map(role -> role.startsWith("ROLE_") ? role : "ROLE_" + role)
                .anyMatch(authorizedRole::equals);
        if (!matchesRole) return;

        var principal = new UsernamePasswordAuthenticationToken(account.getUsername(), null,
                List.of(new SimpleGrantedAuthority(authorizedRole)));
        principal.setDetails(new VerifiedSession(account.getPublicId(), session.getPublicId()));
        SecurityContextHolder.getContext().setAuthentication(principal);
    }
}
