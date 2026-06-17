package com.example.otp.exception;

public class InvalidOtpException extends RuntimeException {

    public InvalidOtpException() {
        super("El OTP es incorrecto");
    }
}
