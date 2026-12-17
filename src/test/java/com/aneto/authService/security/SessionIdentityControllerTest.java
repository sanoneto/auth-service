package com.aneto.authService.security;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SessionIdentityControllerTest {
    @Test void onlyPersistedSessionCanSupplyIdentity() {
        var controller = new SessionIdentityController();
        var actor = new UsernamePasswordAuthenticationToken("fixture", null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        assertEquals(401,controller.identity(actor).getStatusCode().value());
        var id = UUID.randomUUID();
        actor.setDetails(new JwtAuthenticationFilter.VerifiedSession(id, UUID.randomUUID()));
        var response = controller.identity(actor);
        assertEquals(204,response.getStatusCode().value());
        assertEquals(id.toString(),response.getHeaders().getFirst("X-Account-Id"));
        assertEquals("ROLE_USER",response.getHeaders().getFirst("X-Account-Authority"));
        assertNull(response.getBody());
    }
}
