package com.aneto.authService.socket;

import com.aneto.authService.config.SocketIOConfig;
import com.aneto.authService.security.JwtTokenUtil;
import com.aneto.authService.service.JwtTokenService;
import com.aneto.authService.models.JwtToken;
import com.aneto.authService.models.Users;
import com.aneto.authService.enums.UserRole;
import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class SocketIdentityTest {
    @Test void bindToSession() throws Exception {
        int port;
        try (var socket = new ServerSocket(0)) { port = socket.getLocalPort(); }
        var config = new SocketIOConfig();
        ReflectionTestUtils.setField(config, "socketHost", "127.0.0.1");
        ReflectionTestUtils.setField(config, "socketPort", port);
        ReflectionTestUtils.setField(config, "allowedOrigin", "http://localhost:5173");
        var server = config.socketIOServer();
        var jwt = new JwtTokenUtil();
        ReflectionTestUtils.setField(jwt, "secret", UUID.randomUUID().toString());
        ReflectionTestUtils.setField(jwt, "expiration", 60000L);
        jwt.init();
        var sessions = mock(JwtTokenService.class);
        var account = mock(Users.class);
        var id = UUID.randomUUID();
        when(account.getPublicId()).thenReturn(id);
        when(account.getRole()).thenReturn(UserRole.ADMIN);
        when(account.isEnabled()).thenReturn(true);
        var session = mock(JwtToken.class);
        when(session.getUsers()).thenReturn(account);
        String token = jwt.generateToken("test", id, List.of("ADMIN"));
        when(sessions.validateToken(token)).thenReturn(Optional.of(session));
        ReflectionTestUtils.invokeMethod(new SocketHandler(server, jwt, sessions), "init");
        server.start();
        try {
            var http = HttpClient.newHttpClient();
            var uri = URI.create("ws://127.0.0.1:" + port + "/socket.io/?EIO=4&transport=websocket");
            for (String credential : List.of("invalid", token, token)) {
                var messages = new LinkedBlockingQueue<String>();
                var ws = http.newWebSocketBuilder().header("Origin","http://localhost:5173")
                        .buildAsync(uri, new WebSocket.Listener() {
                            public CompletionStage<?> onClose(WebSocket w, int code, String cause) { messages.offer("close"); return null; }
                            public CompletionStage<?> onText(WebSocket w, CharSequence text, boolean last) {
                                messages.offer(text.toString());
                                w.request(1);
                                return null;
                            }
                        }).get(5, TimeUnit.SECONDS);
                assertTrue(messages.poll(4,TimeUnit.SECONDS).startsWith("0"));
                ws.sendText("40/presence,{\"token\":\"" + credential + "\"}", true).join();
                String reply = messages.poll(4,TimeUnit.SECONDS);
                if (credential.equals("invalid") || !account.isEnabled()) {
                    assertTrue(reply != null && (reply.startsWith("44") || reply.startsWith("41") || reply.equals("close")), "expected refusal " + reply);
                } else {
                    assertTrue(reply != null && reply.startsWith("40/presence"), "expected connect " + reply);
                    ws.sendText("42/presence,[\"register\",\"spoof\"]", true).join();
                    ws.sendText("42/presence,[\"request_online_users\",\"\"]", true).join();
                    String list = messages.poll(4,TimeUnit.SECONDS);
                    if (list != null && list.contains("user_connected")) list = messages.poll(4,TimeUnit.SECONDS);
                    assertTrue(list != null && list.contains(id.toString()) && !list.contains("spoof"));
                    when(account.isEnabled()).thenReturn(false);
                }
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "done");
            }
        } finally { server.stop(); }
    }
}
