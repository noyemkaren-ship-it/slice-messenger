package org.example.slice.exceptions;

public class IncorrectEmailOrPassword extends RuntimeException {
    public IncorrectEmailOrPassword(String message) {
        super(message);
    }
}
