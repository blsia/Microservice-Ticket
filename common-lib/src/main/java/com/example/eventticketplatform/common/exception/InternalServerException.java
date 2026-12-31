package com.example.eventticketplatform.common.exception;

/**
 * 500 for server-side failures that must not expose their cause to the client.
 * The message is fixed and safe to return as-is; the real cause is logged by
 * the exception handler.
 */
public class InternalServerException extends EventTicketException {
    public InternalServerException(String message) { super(message); }
    public InternalServerException(String message, Throwable cause) { super(message, cause); }
}
