package com.example.otp.service;

import com.example.otp.config.OtpProperties;
import com.example.otp.dto.GenerateOtpResponse;
import com.example.otp.exception.InvalidOtpException;
import com.example.otp.exception.OtpAlreadyUsedException;
import com.example.otp.exception.OtpExpiredException;
import com.example.otp.exception.OtpNotFoundException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;

@Service
public class OtpService {

    private static final String OTP_KEY_PREFIX = "otp:code:";
    private static final String REQUEST_KEY_PREFIX = "otp:request:";
    private static final String USED_KEY_PREFIX = "otp:used:";
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final StringRedisTemplate redisTemplate;
    private final OtpProperties properties;
    private final SecureRandom secureRandom = new SecureRandom();

    public OtpService(StringRedisTemplate redisTemplate, OtpProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    public GenerateOtpResponse generateOtp(String identifier) {
        String normalizedIdentifier = normalizeIdentifier(identifier);
        String otp = generateNumericOtp();
        String otpKey = otpKey(normalizedIdentifier);
        String requestKey = requestKey(normalizedIdentifier);

        redisTemplate.delete(usedKey(normalizedIdentifier));
        redisTemplate.opsForValue().set(otpKey, hmac(otp), properties.ttl());
        redisTemplate.opsForValue().set(requestKey, "true", properties.ttl().plus(properties.usedMarkerTtl()));

        Instant expiresAt = Instant.now().plus(properties.ttl());
        String exposedOtp = properties.exposeCodeInResponse() ? otp : null;

        return new GenerateOtpResponse(
                normalizedIdentifier,
                exposedOtp,
                expiresAt,
                properties.ttl().toSeconds()
        );
    }

    public void validateOtp(String identifier, String otp) {
        String normalizedIdentifier = normalizeIdentifier(identifier);

        if (Boolean.TRUE.equals(redisTemplate.hasKey(usedKey(normalizedIdentifier)))) {
            throw new OtpAlreadyUsedException();
        }

        String otpKey = otpKey(normalizedIdentifier);
        String storedOtpHash = redisTemplate.opsForValue().get(otpKey);

        if (storedOtpHash == null) {
            throw resolveMissingOtpError(normalizedIdentifier);
        }

        if (!constantTimeEquals(storedOtpHash, hmac(otp))) {
            throw new InvalidOtpException();
        }

        redisTemplate.delete(otpKey);
        redisTemplate.delete(requestKey(normalizedIdentifier));
        redisTemplate.opsForValue().set(usedKey(normalizedIdentifier), "true", properties.usedMarkerTtl());
    }

    private RuntimeException resolveMissingOtpError(String identifier) {
        if (Boolean.TRUE.equals(redisTemplate.hasKey(usedKey(identifier)))) {
            return new OtpAlreadyUsedException();
        }

        if (Boolean.TRUE.equals(redisTemplate.hasKey(requestKey(identifier)))) {
            return new OtpExpiredException();
        }

        return new OtpNotFoundException();
    }

    private String generateNumericOtp() {
        int maxExclusive = (int) Math.pow(10, properties.length());
        int value = secureRandom.nextInt(maxExclusive);
        return String.format("%0" + properties.length() + "d", value);
    }

    private String normalizeIdentifier(String identifier) {
        return identifier.trim().toLowerCase();
    }

    private String otpKey(String identifier) {
        return OTP_KEY_PREFIX + identifier;
    }

    private String requestKey(String identifier) {
        return REQUEST_KEY_PREFIX + identifier;
    }

    private String usedKey(String identifier) {
        return USED_KEY_PREFIX + identifier;
    }

    private String hmac(String value) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            SecretKeySpec key = new SecretKeySpec(
                    properties.hmacSecret().getBytes(StandardCharsets.UTF_8),
                    HMAC_ALGORITHM
            );
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("No fue posible calcular el hash del OTP", exception);
        }
    }

    private boolean constantTimeEquals(String left, String right) {
        return MessageDigestSupport.constantTimeEquals(left, right);
    }
}
