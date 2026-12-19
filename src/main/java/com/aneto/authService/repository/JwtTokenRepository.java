package com.aneto.authService.repository;


import com.aneto.authService.models.JwtToken;
import jakarta.transaction.Transactional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface JwtTokenRepository extends JpaRepository<JwtToken, Long> {

    Optional<JwtToken> findByUsersId(Long userId);

    @EntityGraph(attributePaths = "users")
    Optional<JwtToken> findByToken(String token);

    @Modifying
    @Transactional
    @Query("UPDATE JwtToken t SET t.revoked = true WHERE t.publicId = :sessionId AND t.users.publicId = :accountId")
    void revoke(@Param("sessionId") UUID sessionId, @Param("accountId") UUID accountId);

    @Modifying
    @Transactional
    @Query("DELETE FROM JwtToken t WHERE t.users.id = :userId")
    void deleteByUsersId(Long userId);

    Optional<JwtToken> findTopByUsers_UsernameAndRevokedFalseOrderByExpiresAtDesc(String username);
}