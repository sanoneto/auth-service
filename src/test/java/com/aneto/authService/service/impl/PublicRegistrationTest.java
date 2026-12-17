package com.aneto.authService.service.impl;

import com.aneto.authService.dto.request.UserCredentialsRequest;
import com.aneto.authService.enums.UserRole;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class PublicRegistrationTest {
    @ParameterizedTest
    @NullSource
    @EnumSource(value=UserRole.class, mode=EnumSource.Mode.EXCLUDE, names={"USER","ESTAGIARIO"})
    void rejectsPrivilegedRoleBeforeLookingUpAccountsOrSendingEmail(UserRole role) {
        var service = mock(AuthServiceImpl.class, CALLS_REAL_METHODS);
        var request = new UserCredentialsRequest("fixture", "fixture", role, "fixture@example.invalid", "fixture", null);
        assertThrows(SecurityException.class, () -> service.registrarUsers(request));
        verify(service,never()).existeUsers(anyString());
    }
}
