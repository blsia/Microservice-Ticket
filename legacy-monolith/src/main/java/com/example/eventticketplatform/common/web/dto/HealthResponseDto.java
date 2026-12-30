package com.example.eventticketplatform.common.web.dto;

public record HealthResponseDto(String status) {

    public static HealthResponseDto up() {
        return new HealthResponseDto("UP");
    }

    public static HealthResponseDto down() {
        return new HealthResponseDto("DOWN");
    }
}
