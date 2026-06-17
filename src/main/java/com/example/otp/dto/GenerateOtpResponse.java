package com.example.otp.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record GenerateOtpResponse(
        String identifier,
        String otp,
        Instant expiresAt,
        long expiresInSeconds
) {
}
