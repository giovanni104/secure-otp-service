package com.example.otp.exception;

public class OtpNotFoundException extends RuntimeException {

    public OtpNotFoundException() {
        super("El OTP no existe");
    }
}
