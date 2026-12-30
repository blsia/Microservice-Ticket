package com.example.eventticketplatform.user.web.dto;

import java.util.UUID;

public record UserDto(UUID id, String name, String email) {}
