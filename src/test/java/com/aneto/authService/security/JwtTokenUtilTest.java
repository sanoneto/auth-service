package com.aneto.authService.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JwtTokenUtilTest {
    @Test
    void signsStableAccountIdAndKeepsLegacyClaimsAcrossUsernameChanges() {
        String key = "x".repeat(64);
        var signer = new JwtTokenUtil();
        ReflectionTestUtils.setField(signer, "secret", key);
        ReflectionTestUtils.setField(signer, "expiration", 60000L);
        signer.init();
        var parser = Jwts.parserBuilder().setSigningKey(Keys.hmacShaKeyFor(key.getBytes(StandardCharsets.UTF_8))).build();
        UUID account = UUID.randomUUID();
        var roles = List.of("USER");
        var first = parser.parseClaimsJws(signer.generateToken("former", account, roles)).getBody();
        var renamed = parser.parseClaimsJws(signer.generateToken("current", account, roles)).getBody();
        assertEquals("former", first.getSubject());
        assertEquals("current", renamed.getSubject());
        assertEquals(roles, first.get("roles"));
        assertEquals(account.toString(), first.get("userPublicId"));
        assertEquals(first.get("userPublicId"), renamed.get("userPublicId"));
        assertNotNull(first.getExpiration());
        assertNotNull(first.getId());
        assertNotEquals(first.getId(), renamed.getId());
    }
}
