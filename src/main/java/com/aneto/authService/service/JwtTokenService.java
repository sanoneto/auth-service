package com.aneto.authService.service;



import com.aneto.authService.models.JwtToken;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface JwtTokenService {
    void saveToken(String token, UUID userPublicId, Instant issuedAt, Instant expiresAt);

    Optional<JwtToken> findByToken(String token);

    void revoke(UUID sessionId, UUID accountId);


    // (opcionalmente) utilitário para checar expirado
    default boolean isExpired(JwtToken jwtToken) {
        return jwtToken == null || jwtToken.getExpiresAt().isBefore(Instant.now());
    }

    Optional<JwtToken> getReusableTokenForUser(String username);


    // Busca e valida um token.
    Optional<JwtToken> validateToken(String token);
}
