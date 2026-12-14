package org.example.slice.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class CallWebSocketHandler extends TextWebSocketHandler {

    private final ObjectMapper objectMapper = new ObjectMapper();

    // callId -> set of sessions
    private final Map<String, Set<WebSocketSession>> rooms = new ConcurrentHashMap<>();

    // sessionId -> userId (из cookie при handshake)
    private final Map<String, String> sessionUsers = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        String userId = extractUserId(session);
        if (userId == null) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("userId cookie required"));
            return;
        }
        sessionUsers.put(session.getId(), userId);

        String callId = extractCallId(session);
        if (callId == null) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("callId required"));
            return;
        }

        rooms.computeIfAbsent(callId, k -> ConcurrentHashMap.newKeySet()).add(session);
        broadcast(callId, new CallMessage("join", userId, callId, null));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        String userId = sessionUsers.get(session.getId());
        String callId = extractCallId(session);
        if (userId == null || callId == null) return;

        CallMessage incoming = objectMapper.readValue(message.getPayload(), CallMessage.class);
        CallMessage outgoing = new CallMessage(
                incoming.type(),
                userId,
                callId,
                incoming.payload()
        );
        broadcast(callId, outgoing);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        String userId = sessionUsers.remove(session.getId());
        String callId = extractCallId(session);
        if (callId == null) return;

        Set<WebSocketSession> room = rooms.get(callId);
        if (room != null) {
            room.remove(session);
            if (room.isEmpty()) rooms.remove(callId);
        }
        if (userId != null) {
            broadcast(callId, new CallMessage("leave", userId, callId, null));
        }
    }

    // ---------- публичный API для REST-контроллера ----------

    public void sendToRoom(String callId, CallMessage msg) {
        broadcast(callId, msg);
    }

    // ---------- внутреннее ----------

    private void broadcast(String callId, CallMessage msg) {
        Set<WebSocketSession> room = rooms.get(callId);
        if (room == null) return;
        String json;
        try {
            json = objectMapper.writeValueAsString(msg);
        } catch (Exception e) {
            return;
        }
        for (WebSocketSession s : room) {
            try {
                if (s.isOpen()) s.sendMessage(new TextMessage(json));
            } catch (Exception ignored) {}
        }
    }

    private String extractUserId(WebSocketSession session) {
        return extractCookie(session, "userId");
    }

    private String extractCallId(WebSocketSession session) {
        if (session.getUri() == null) return null;
        String query = session.getUri().getQuery();
        if (query == null) return null;
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && kv[0].equals("callId")) return kv[1];
        }
        return null;
    }

    private String extractCookie(WebSocketSession session, String name) {
        java.util.List<String> headers = session.getHandshakeHeaders().get("Cookie");
        if (headers == null) return null;
        for (String header : headers) {
            for (String cookie : header.split(";")) {
                String[] kv = cookie.trim().split("=", 2);
                if (kv.length == 2 && kv[0].equals(name)) return kv[1];
            }
        }
        return null;
    }
}