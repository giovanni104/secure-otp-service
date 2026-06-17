package com.example.otp.controller;

import com.example.otp.dto.GenerateOtpRequest;
import com.example.otp.dto.GenerateOtpResponse;
import com.example.otp.dto.ValidateOtpRequest;
import com.example.otp.dto.ValidateOtpResponse;
import com.example.otp.service.OtpService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/otp")
public class OtpController {

    private final OtpService otpService;

    public OtpController(OtpService otpService) {
        this.otpService = otpService;
    }

    @PostMapping("/generate")
    @ResponseStatus(HttpStatus.CREATED)
    public GenerateOtpResponse generate(@Valid @RequestBody GenerateOtpRequest request) {
        return otpService.generateOtp(request.identifier());
    }

    @PostMapping("/validate")
    public ValidateOtpResponse validate(@Valid @RequestBody ValidateOtpRequest request) {
        otpService.validateOtp(request.identifier(), request.otp());
        return new ValidateOtpResponse(true, "OTP validado correctamente");
    }
}
