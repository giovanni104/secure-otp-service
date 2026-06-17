package com.example.otp.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "otp")
public record OtpProperties(
        @Min(4) int length,
        @NotNull Duration ttl,
        @NotNull Duration usedMarkerTtl,
        @NotBlank String hmacSecret,
        boolean exposeCodeInResponse
) {
}
