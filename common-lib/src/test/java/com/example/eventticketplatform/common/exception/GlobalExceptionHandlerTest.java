package com.example.eventticketplatform.common.exception;

import com.example.eventticketplatform.common.dto.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final HttpServletRequest request = request("GET", "/api/v1/test");

    @Test
    void genericExceptionReturnsFixedMessageWithoutLeakingDetails() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleGeneric(new RuntimeException("secret sql"), request);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        ApiErrorResponse body = response.getBody();
        assertNotNull(body);
        assertEquals("Internal server error", body.message());
        assertFalse(body.message().contains("secret sql"));
    }

    @Test
    void internalServerExceptionHidesCauseAndMessage() {
        ResponseEntity<ApiErrorResponse> response = handler.handleInternal(
                new InternalServerException("Failed to generate QR code",
                        new IllegalStateException("zxing internal details")), request);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Internal server error", response.getBody().message());
        assertFalse(response.getBody().message().contains("zxing"));
    }

    @Test
    void forbiddenExceptionReturns403WithMessage() {
        ResponseEntity<ApiErrorResponse> response = handler.handleForbidden(
                new ForbiddenException("Not the owner"), request);

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Not the owner", response.getBody().message());
    }

    @Test
    void missingRequestParameterIsBadRequestNotServerError() {
        ResponseEntity<ApiErrorResponse> response = handler.handleMissingParameter(
                new MissingServletRequestParameterException("eventId", "UUID"), request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Required request parameter is missing: eventId", response.getBody().message());
    }

    @Test
    void typeMismatchIsBadRequestNotServerError() {
        ResponseEntity<ApiErrorResponse> response = handler.handleTypeMismatch(
                new MethodArgumentTypeMismatchException("not-a-uuid", java.util.UUID.class, "id", null, null),
                request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Invalid value for parameter: id", response.getBody().message());
        assertFalse(response.getBody().message().contains("not-a-uuid"));
    }

    @Test
    void malformedJsonBodyIsBadRequestWithGenericMessage() {
        ResponseEntity<ApiErrorResponse> response = handler.handleNotReadable(
                new HttpMessageNotReadableException("JSON parse error: Cannot deserialize value of type `java.util.UUID`"),
                request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Malformed request body", response.getBody().message());
        assertFalse(response.getBody().message().contains("deserialize"));
    }

    private static HttpServletRequest request(String method, String uri) {
        return (HttpServletRequest) Proxy.newProxyInstance(
                GlobalExceptionHandlerTest.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class},
                (proxy, calledMethod, args) -> switch (calledMethod.getName()) {
                    case "getMethod" -> method;
                    case "getRequestURI" -> uri;
                    default -> null;
                });
    }
}
