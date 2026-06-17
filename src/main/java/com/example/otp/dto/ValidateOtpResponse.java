package com.example.otp.dto;

public record ValidateOtpResponse(
        boolean valid,
        String message
) {
}
