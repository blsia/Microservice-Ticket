package com.example.eventticketplatform.common.exception;

public class EventTicketException extends RuntimeException {
    public EventTicketException(String message) { super(message); }
    public EventTicketException(String message, Throwable cause) { super(message, cause); }
}
