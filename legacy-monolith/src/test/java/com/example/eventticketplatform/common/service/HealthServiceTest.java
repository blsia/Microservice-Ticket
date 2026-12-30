package com.example.eventticketplatform.common.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HealthServiceTest {

    @Mock
    private DataSource dataSource;

    @Mock
    private Connection connection;

    @InjectMocks
    private HealthService healthService;

    @Test
    void returnsTrueWhenConnectionIsValid() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(2)).thenReturn(true);

        assertTrue(healthService.isDatabaseHealthy());
    }

    @Test
    void returnsFalseWhenConnectionIsInvalid() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(2)).thenReturn(false);

        assertFalse(healthService.isDatabaseHealthy());
    }

    @Test
    void returnsFalseWhenConnectionFails() throws SQLException {
        when(dataSource.getConnection()).thenThrow(new SQLException("database unavailable"));

        assertFalse(healthService.isDatabaseHealthy());
    }
}
