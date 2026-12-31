package com.example.eventticketplatform.common.exception;

/** 403 for authenticated callers that are not allowed to perform the action. */
public class ForbiddenException extends EventTicketException {
    public ForbiddenException(String message) { super(message); }
}
