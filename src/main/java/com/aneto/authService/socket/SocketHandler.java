package com.aneto.authService.socket;

import com.aneto.authService.security.JwtAuthenticationFilter;
import com.aneto.authService.security.JwtTokenUtil;
import com.aneto.authService.service.JwtTokenService;
import com.corundumstudio.socketio.AuthTokenResult;
import com.corundumstudio.socketio.SocketIOClient;
import com.corundumstudio.socketio.SocketIOServer;
import com.corundumstudio.socketio.listener.DataListener;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
@RequiredArgsConstructor
public class SocketHandler {

    private final SocketIOServer server;
    private final JwtTokenUtil jwt;
    private final JwtTokenService sessions;

    AuthTokenResult authenticate(Object data, SocketIOClient client) {
        if (data instanceof Map<?, ?> fields && fields.get("token") instanceof String token) {
            try {
                var actor = new JwtAuthenticationFilter(jwt, sessions).verify(token);
                if (actor != null && actor.getDetails() instanceof JwtAuthenticationFilter.VerifiedSession verified) {
                    client.set("identity", verified.accountId().toString());
                    client.set("credential", token);
                    return AuthTokenResult.AuthTokenResultSuccess;
                }
            } catch (RuntimeException invalid) {
                log.debug("Sessão Socket.IO recusada");
            }
        }
        return new AuthTokenResult(false, Map.of("message","Unauthorized"));
    }

    private boolean admin(SocketIOClient client) {
        try {
            var actor = new JwtAuthenticationFilter(jwt, sessions).verify(client.get("credential"));
            return actor != null && actor.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        } catch (RuntimeException invalid) {
            return false;
        }
    }

    // Armazena as sessões ativas. Key: publicId
    private static final Map<String, SocketUserSession> onlineUsers = new ConcurrentHashMap<>();

    // DTO interno para envio de dados
    @Getter
    public static class SocketUserSession {
        private final String publicId;
        private final String device;
        private final UUID sessionId;

        public SocketUserSession(String publicId, String device, UUID sessionId) {
            this.publicId = publicId;
            this.device = device;
            this.sessionId = sessionId;
        }
    }

    /**
     * Configuramos apenas os listeners aqui.
     * O arranque do servidor (server.start()) é gerido pela classe SocketServerRunner.
     */
    @PostConstruct
    private void init() {
        log.info("Configurando Listeners do Socket.IO...");
        setupListeners();
    }

    private void setupListeners() {
        var presence = server.addNamespace("/presence");
        presence.addAuthTokenListener(this::authenticate);
        presence.addConnectListener(client -> {
            String id = client.get("identity");
            if (id == null) {
                client.disconnect();
                return;
            }
            if (admin(client)) client.joinRoom("presence-admin");
            registerUser(client, id);
        });
        // "register" é o evento emitido pelo frontend (services/socket.js); "register_user" mantém-se por compatibilidade
        DataListener<String> registerListener = (client, publicId, ackRequest) -> registerUser(client, publicId);
        presence.addEventListener("register", String.class, registerListener);
        presence.addEventListener("register_user", String.class, registerListener);

        // --- PEDIDO DE LISTA ONLINE ---
        presence.addEventListener("request_online_users", String.class, (client, data, ackRequest) -> {
            if (!admin(client)) return;
            Collection<SocketUserSession> sessions = onlineUsers.values();
            client.sendEvent("get_online_users_details", sessions);
        });

        // --- DESCONEXÃO ---
        presence.addDisconnectListener(client -> {
            String publicId = client.get("publicId");
            if (publicId != null) {
                SocketUserSession session = onlineUsers.get(publicId);
                // Remove apenas se a sessionId for a mesma para evitar inconsistência em multiplas abas
                if (session != null && session.getSessionId().equals(client.getSessionId())) {
                    onlineUsers.remove(publicId);
                    log.info("Utilizador desconectado: {} [Session: {}]", publicId, client.getSessionId());
                    notifyAdmins("user_disconnected", publicId);
                }
            }
        });
    }

    private void registerUser(SocketIOClient client, String publicId) {
        if (publicId == null || !publicId.equals(client.get("identity")) || client.get("publicId") != null) return;
        String userAgent = client.getHandshakeData().getHttpHeaders().get("User-Agent");
        String deviceDetail = parseUserAgent(userAgent);

        SocketUserSession session = new SocketUserSession(publicId, deviceDetail, client.getSessionId());
        onlineUsers.put(publicId, session);

        // Guarda o publicId na sessão do socket para facilitar a desconexão
        client.set("publicId", publicId);

        log.info("Utilizador conectado: {} [Device: {}] [Session: {}]", publicId, deviceDetail, client.getSessionId());
        notifyAdmins("user_connected", publicId);
    }

    // Método útil para enviar eventos a todos os clientes a partir de outros pontos do sistema
    public void sendToAll(String event, Object data) {
        notifyAdmins(event, data);
    }

    public void notifyAdmins(String event, Object data) {
        for (var client : server.getNamespace("/presence").getRoomOperations("presence-admin").getClients()) {
            if (admin(client)) client.sendEvent(event, data);
            else client.disconnect();
        }
    }

    private String parseUserAgent(String ua) {
        if (ua == null) return "Desconhecido";
        String userAgent = ua.toLowerCase();
        if (userAgent.contains("mobi")) return "Telemóvel";
        if (userAgent.contains("edge")) return "Edge";
        if (userAgent.contains("firefox")) return "Firefox";
        if (userAgent.contains("chrome")) return "Chrome";
        if (userAgent.contains("safari")) return "Safari";
        return "Desktop";
    }
}