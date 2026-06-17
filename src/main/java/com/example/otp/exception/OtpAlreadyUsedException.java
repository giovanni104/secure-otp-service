package com.example.otp.exception;

public class OtpAlreadyUsedException extends RuntimeException {

    public OtpAlreadyUsedException() {
        super("El OTP ya fue usado");
    }
}
