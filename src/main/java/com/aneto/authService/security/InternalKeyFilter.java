package com.aneto.authService.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

@RequiredArgsConstructor
public class InternalKeyFilter extends OncePerRequestFilter {
    private final String internalKey;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest req,
                                    @NonNull HttpServletResponse res,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        String sent = req.getHeader("X-Internal-Key");
        String uri = req.getRequestURI();
        boolean isAllowedInternalUri = uri.startsWith("/api/auth/telegram-id/")
                || uri.startsWith("/api/auth/notificacao-contacto/")
                || uri.startsWith("/api/auth/admins-contacto");

        if (internalKey != null && !internalKey.isBlank() && sent != null
                && isAllowedInternalUri
                && MessageDigest.isEqual(
                internalKey.getBytes(StandardCharsets.UTF_8),
                sent.getBytes(StandardCharsets.UTF_8))) {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("internal-service", null,
                            List.of(new SimpleGrantedAuthority("ROLE_INTERNAL"))));
        }
        chain.doFilter(req, res);
    }
}