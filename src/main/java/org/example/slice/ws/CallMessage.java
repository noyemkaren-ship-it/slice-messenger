package org.example.slice.ws;

public record CallMessage(
        String type,
        String fromUserId,
        String callId,
        Object payload
) {}
