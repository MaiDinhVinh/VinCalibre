package com.vincalibre.vincalibre.config;

/** Startup cannot continue because of the database. {@code action} tells the reader what to do about it. */
public class DatabaseSetupException extends RuntimeException {

    private final String action;

    public DatabaseSetupException(String message, String action, Throwable cause) {
        super(message, cause);
        this.action = action;
    }

    public String getAction() {
        return action;
    }
}
