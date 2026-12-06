package com.aneto.authService.controller;

import com.aneto.authService.dto.request.LoginRequest;
import com.aneto.authService.dto.request.PasswordResetRequest;
import com.aneto.authService.dto.request.UpdateUserRequest;
import com.aneto.authService.dto.request.UserCredentialsRequest;
import com.aneto.authService.dto.response.LoginResponse;
import com.aneto.authService.dto.response.UserNotificationContactDTO;
import com.aneto.authService.mapper.RequestMapper;
import com.aneto.authService.models.Users;
import com.aneto.authService.service.AuthService;
import com.corundumstudio.socketio.SocketIOServer;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final AuthService authService;
    private final SocketIOServer socketIOServer;
    private final RequestMapper requestMapper;

    @Operation(summary = "Autentica um usuário")
    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody @Valid LoginRequest loginRequest) {
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(loginRequest.username(), loginRequest.password())
        );

        Users usuario = authService.findPorUsername(loginRequest.username());

        if (Boolean.TRUE.equals(usuario.getMfaEnabled())) {
            log.info("MFA requerido para o utilizador: {}", usuario.getUsername());
            return ResponseEntity.ok(Map.of(
                    "mfaRequired", true,
                    "username", usuario.getUsername()
            ));
        }

        String token = authService.saveToken(usuario);

        socketIOServer.getBroadcastOperations().sendEvent("user_connected", usuario.getPublicId());

        String message = "Logado";
        log.info("Utilizador com numeroSocio {} realizou login com o numero .", usuario.getNumeroSocio());
        return ResponseEntity.ok(requestMapper.mapToUserResponse(usuario, token, message));
    }

    @Operation(summary = "Realiza o logout do utilizador")
    @PostMapping("/logout/{publicId}")
    public ResponseEntity<?> logout(
            @PathVariable String publicId,
            @RequestHeader(value = "X-User-Name", required = false) String authUsername,
            Authentication authentication) {

        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Sessão não autenticada.");
        }

        Users usuario = resolveAuthenticatedUser(authentication.getName(), authUsername);

        if (usuario.getPublicId() == null || !usuario.getPublicId().toString().equalsIgnoreCase(publicId)) {
            log.warn("Utilizador {} tentou fazer logout do publicId {}", usuario.getUsername(), publicId);
            throw new AccessDeniedException("Não pode terminar a sessão de outro utilizador.");
        }

        socketIOServer.getBroadcastOperations().sendEvent("user_disconnected", publicId);

        log.info("Utilizador com PublicID {} realizou logout.", publicId);
        return ResponseEntity.ok("Logout efetuado com sucesso.");
    }

    private Users resolveAuthenticatedUser(String principalName, String authUsername) {
        try {
            java.util.UUID parsedUuid = java.util.UUID.fromString(principalName.trim());
            return authService.findPorPublicId(parsedUuid);
        } catch (IllegalArgumentException ignored) {
            String lookupUsername = (authUsername != null && !authUsername.isBlank())
                    ? authUsername.trim()
                    : principalName.trim();
            return authService.findPorUsername(lookupUsername);
        }
    }

    @Operation(summary = "Verifica o código MFA e finaliza o login")
    @PostMapping("/verify-mfa")
    public ResponseEntity<?> verifyMfa(@RequestBody Map<String, String> request) {
        String username = request.get("username");
        String code = request.get("code");

        boolean isCodeValid = authService.verificarCodigoMfa(username, code);

        if (isCodeValid) {
            Users usuario = authService.findPorUsername(username);
            String token = authService.saveToken(usuario);

            socketIOServer.getBroadcastOperations().sendEvent("user_connected", usuario.getPublicId());

            String message = "Logado";
            log.info("Utilizador com numeroSocio {} realizou login .", usuario.getNumeroSocio());
            return ResponseEntity.ok(requestMapper.mapToUserResponse(usuario, token, message));
        } else {
            log.warn("Tentativa de login MFA falhou para o utilizador: {}", username);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
    }

    @Operation(summary = "Atualiza módulos permitidos do utilizador")
    @PutMapping("/users/{publicId}/permissions")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> atualizarPermissoes(
            @PathVariable String publicId,
            @RequestBody Map<String, List<String>> request) {

        List<String> modulos = request.get("allowedModules");
        authService.atualizarPermissoesUtilizador(publicId, modulos);
        return ResponseEntity.ok("Permissões atualizadas!");
    }

    // =========================================================================
    // ENDPOINTS MFA
    // =========================================================================

    @Operation(summary = "Gera o QR Code para configurar o MFA")
    @GetMapping("/mfa-setup")
    public ResponseEntity<?> setupMfa(Authentication authentication) {
        return ResponseEntity.ok(authService.setupMfa(authentication.getName()));
    }

    @Operation(summary = "Ativa o MFA após validar o primeiro código")
    @PostMapping("/mfa-activate")
    public ResponseEntity<?> activateMfa(
            Authentication authentication,
            @RequestBody Map<String, String> body) {

        String code = body.get("code");

        authService.activateMfa(authentication.getName(), code);
        return ResponseEntity.ok("MFA ativado com sucesso!");
    }

    @Operation(summary = "Altera o status do MFA (Ligar/Desligar)")
    @PostMapping("/mfa-status")
    public ResponseEntity<?> mudarStatusMfa(
            @RequestParam String username,
            @RequestParam boolean status) {

        Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        String authenticatedUser;

        if (principal instanceof UserDetails) {
            authenticatedUser = ((UserDetails) principal).getUsername();
        } else {
            authenticatedUser = principal.toString();
        }

        if (!authenticatedUser.equals(username)) {
            log.warn("Utilizador {} tentou alterar MFA de {}", authenticatedUser, username);
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("Não tens permissão para alterar o MFA de outra conta.");
        }

        authService.mudarStatusMfa(username, status);
        return ResponseEntity.ok("Status do MFA atualizado.");
    }

    // =========================================================================
    // GESTÃO DE UTILIZADORES
    // =========================================================================

    @Operation(summary = "Regista um novo utilizador no sistema")
    @PostMapping("/register")
    public ResponseEntity<?> registrarUsers(@RequestBody @Valid UserCredentialsRequest request) {
        return ResponseEntity.ok(authService.registrarUsers(request));
    }

    @Operation(summary = "Verifica o código de ativação da conta")
    @PostMapping("/verify")
    public ResponseEntity<?> verifyCode(@RequestBody UserCredentialsRequest request) {
        return ResponseEntity.ok(authService.verificarCodigo(request));
    }

    @Operation(summary = "Solicita a recuperação de password via e-mail")
    @PostMapping("/recuperar-password")
    public ResponseEntity<?> requestPasswordReset(@RequestBody PasswordResetRequest request) {
        authService.createPasswordResetTokenForUser(request.email());
        return ResponseEntity.ok("Instruções de recuperação enviadas.");
    }

    @Operation(summary = "Redefine a password usando o token enviado")
    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@RequestBody PasswordResetRequest request) {
        if (request.token() == null || request.newPassword() == null) {
            return ResponseEntity.badRequest().body("Dados obrigatórios ausentes.");
        }
        authService.resetPassword(request.token(), request.newPassword());
        return ResponseEntity.ok("Password redefinida com sucesso!");
    }

    @Operation(summary = "Edita os dados de um utilizador existente")
    @PutMapping("/users/{publicId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> editarUtilizador(
            @PathVariable String publicId,
            @RequestBody @Valid UpdateUserRequest request) {
        authService.atualizarUtilizador(publicId, request);
        return ResponseEntity.ok("Utilizador atualizado!");
    }

    @Operation(summary = "Elimina um utilizador permanentemente")
    @DeleteMapping("/users/{publicId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> eliminarUtilizador(@PathVariable String publicId) {
        authService.eliminarUtilizador(publicId);
        socketIOServer.getBroadcastOperations().sendEvent("user_disconnected", publicId);
        return ResponseEntity.ok("Utilizador eliminado!");
    }

    @Operation(summary = "Lista todos os utilizadores registados")
    @GetMapping("/users")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA')")
    public ResponseEntity<?> getListUsers() {
        return ResponseEntity.ok(authService.findAll());
    }

    // =========================================================================
    // INTEGRAÇÕES EXTERNAS
    // =========================================================================

    @Operation(summary = "Login/Registo via Google OAuth2")
    @PostMapping("/google")
    public ResponseEntity<?> googleLogin(@RequestBody Map<String, String> data) {
        LoginResponse response = authService.getLoginResponse(data);
        if (response != null && response.publicId() != null) {
            socketIOServer.getBroadcastOperations().sendEvent("user_connected", response.publicId());
        }
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "Login/Registo via Facebook")
    @PostMapping("/facebook")
    public ResponseEntity<?> facebookLogin(@RequestBody Map<String, String> data) {
        return ResponseEntity.ok(authService.processarLoginFacebook(data));
    }

    @Operation(summary = "Remove o vínculo da conta com o Telegram")
    @PostMapping("/desvincular-telegram/{username}")
    @PreAuthorize("hasRole('ADMIN') or #username == authentication.name")
    public ResponseEntity<?> unlinkTelegram(@PathVariable("username") String username) {
        log.info("Recebida solicitação para desvincular telegram do user: {}", username);
        authService.unlinkTelegram(username);
        return ResponseEntity.ok("Telegram desvinculado.");
    }

    @Operation(summary = "Obtém o Chat ID do Telegram do utilizador")
    @PreAuthorize("#username == authentication.name or hasAnyRole('ADMIN','INTERNAL')")
    @GetMapping("/telegram-id/{username}")
    public ResponseEntity<?> getTelegramChatId(@PathVariable String username) {
        String chatId = authService.obterTelegramChatId(username);
        return (chatId == null) ? ResponseEntity.noContent().build() : ResponseEntity.ok(chatId);
    }

    @Operation(summary = "Obtém dados de contacto para notificações do utilizador")
    @PreAuthorize("hasAnyRole('ADMIN','INTERNAL')")
    @GetMapping("/notificacao-contacto/{username}")
    public ResponseEntity<UserNotificationContactDTO> obterContactoNotificacao(@PathVariable String username) {
        try {
            Users user = authService.findPorUsername(username);
            return ResponseEntity.ok(new UserNotificationContactDTO(
                    user.getUsername(),
                    user.getEmail(),
                    user.getTelegramChatId(),
                    user.getRole() != null ? user.getRole().name() : "USER"
            ));
        } catch (Exception e) {
            return ResponseEntity.notFound().build();
        }
    }

    @Operation(summary = "Lista contactos de notificação dos administradores")
    @PreAuthorize("hasAnyRole('ADMIN','INTERNAL')")
    @GetMapping("/admins-contacto")
    public ResponseEntity<List<UserNotificationContactDTO>> listarAdminsContacto() {
        List<UserNotificationContactDTO> admins = authService.findAll().stream()
                .filter(u -> u.role() != null && u.role().toUpperCase().contains("ADMIN"))
                .map(u -> {
                    Users full = authService.findPorUsername(u.username());
                    return new UserNotificationContactDTO(
                            full.getUsername(),
                            full.getEmail(),
                            full.getTelegramChatId(),
                            "ADMIN"
                    );
                })
                .toList();
        return ResponseEntity.ok(admins);
    }
}