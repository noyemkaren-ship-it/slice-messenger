package org.example.slice.exceptions;

public class UserNotBeFound extends RuntimeException {
    public UserNotBeFound(String message) {
        super(message);
    }
}
