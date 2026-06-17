package com.example.otp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ValidateOtpRequest(
        @NotBlank(message = "El identificador es obligatorio")
        @Size(max = 180, message = "El identificador no debe superar 180 caracteres")
        String identifier,

        @NotBlank(message = "El OTP es obligatorio")
        @Pattern(regexp = "\\d{6}", message = "El OTP debe tener 6 digitos numericos")
        String otp
) {
}
