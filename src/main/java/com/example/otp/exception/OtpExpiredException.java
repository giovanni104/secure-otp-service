package com.example.otp.exception;

public class OtpExpiredException extends RuntimeException {

    public OtpExpiredException() {
        super("El OTP esta vencido");
    }
}
