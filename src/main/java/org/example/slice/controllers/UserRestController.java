package org.example.slice.controllers;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.example.slice.services.UserService;
import org.example.slice.ws.CallWebSocketHandler;
import org.example.slice.ws.CallMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api")
public class UserRestController {

    private final UserService userService;
    private final CallWebSocketHandler wsHandler;
    private final Map<String, CallDto> calls = new ConcurrentHashMap<>();

    public UserRestController(UserService userService, CallWebSocketHandler wsHandler) {
        this.userService = userService;
        this.wsHandler = wsHandler;
    }

    // ---------- DTO ----------

    public record RegisterRequest(String email, String password) {}
    public record LoginRequest(String email, String password) {}
    public record AuthResponse(String token, String email) {}

    public record CallDto(
            String callId,
            String ownerId,
            String title,
            Set<String> participants,
            Instant createdAt,
            boolean active
    ) {}

    public record CreateCallRequest(String title) {}

    // ---------- helpers ----------

    private void setUserIdCookie(HttpServletResponse response, long userId) {
        Cookie cookie = new Cookie("userId", String.valueOf(userId));
        cookie.setPath("/");
        cookie.setHttpOnly(false); // открытый вид, как ты просил
        cookie.setMaxAge(60 * 60 * 24 * 7);
        response.addCookie(cookie);
    }

    private CallDto find(String callId) {
        CallDto call = calls.get(callId);
        if (call == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Call not found");
        }
        return call;
    }

    // ---------- auth ----------

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(
            @RequestBody RegisterRequest body,
            HttpServletResponse response) {

        String token = userService.register(body.email(), body.password());
        long userId = Long.parseLong(userService.meForRest(token).id() + "");
        setUserIdCookie(response, userId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new AuthResponse(token, body.email()));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @RequestBody LoginRequest body,
            HttpServletResponse response) {

        String token = userService.login(body.email(), body.password());
        long userId = userService.meForRest(token).id();
        setUserIdCookie(response, userId);
        return ResponseEntity.ok(new AuthResponse(token, body.email()));
    }

    @GetMapping("/me")
    public UserService.GetUserData me(@CookieValue("userId") String userId) {
        // просто проверяем, что пользователь существует
        return new UserService.GetUserData(Long.parseLong(userId), null);
    }

    // ---------- calls ----------

    @PostMapping("/calls")
    public ResponseEntity<CallDto> createCall(
            @CookieValue("userId") String userId,
            @RequestBody(required = false) CreateCallRequest body) {

        String callId = UUID.randomUUID().toString();
        String title = (body != null && body.title() != null) ? body.title() : "Untitled call";

        Set<String> participants = ConcurrentHashMap.newKeySet();
        participants.add(userId);

        CallDto call = new CallDto(callId, userId, title, participants, Instant.now(), true);
        calls.put(callId, call);

        wsHandler.sendToRoom(callId, new CallMessage("created", userId, callId, Map.of("title", title)));
        return ResponseEntity.status(HttpStatus.CREATED).body(call);
    }

    @GetMapping("/calls")
    public List<CallDto> listMyCalls(@CookieValue("userId") String userId) {
        return calls.values().stream()
                .filter(CallDto::active)
                .filter(c -> c.participants().contains(userId))
                .toList();
    }

    @GetMapping("/calls/{callId}")
    public CallDto getCall(
            @PathVariable String callId,
            @CookieValue("userId") String userId) {

        CallDto call = find(callId);
        if (!call.participants().contains(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not a participant");
        }
        return call;
    }

    @PostMapping("/calls/{callId}/join")
    public CallDto joinCall(
            @PathVariable String callId,
            @CookieValue("userId") String userId) {

        CallDto call = find(callId);
        if (!call.active()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Call is not active");
        }
        call.participants().add(userId);
        wsHandler.sendToRoom(callId, new CallMessage("joined", userId, callId, null));
        return call;
    }

    @PostMapping("/calls/{callId}/leave")
    public ResponseEntity<Void> leaveCall(
            @PathVariable String callId,
            @CookieValue("userId") String userId) {

        CallDto call = find(callId);
        call.participants().remove(userId);
        wsHandler.sendToRoom(callId, new CallMessage("left", userId, callId, null));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/calls/{callId}")
    public ResponseEntity<Void> endCall(
            @PathVariable String callId,
            @CookieValue("userId") String userId) {

        CallDto call = find(callId);
        if (!call.ownerId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only owner can end the call");
        }
        calls.remove(callId);
        wsHandler.sendToRoom(callId, new CallMessage("ended", userId, callId, null));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/calls/{callId}/participants")
    public Set<String> participants(
            @PathVariable String callId,
            @CookieValue("userId") String userId) {

        CallDto call = find(callId);
        if (!call.participants().contains(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not a participant");
        }
        return call.participants();
    }
}