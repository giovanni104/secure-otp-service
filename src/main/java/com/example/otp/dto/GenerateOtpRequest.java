package com.example.otp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GenerateOtpRequest(
        @NotBlank(message = "El identificador es obligatorio")
        @Size(max = 180, message = "El identificador no debe superar 180 caracteres")
        String identifier
) {
}
