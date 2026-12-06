package com.github.kyanbrix.restapi.utils;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;

/**
 * Turns an IP address into a keyed hash (HMAC-SHA256 with the secret {@code ip.salt}), so two
 * verifications from the same network can be matched without ever storing the address itself.
 */
@Component
public class IpHasher {

    private final String salt;

    public IpHasher(@Value("${ip.salt:}") String salt) {
        this.salt = salt;
        if (isBlank(salt)) {
            System.out.println("[alt-check] ip.salt not set — network signal disabled");
        }
    }

    /** 64 lowercase hex characters, or null when the salt or the IP is missing. */
    public String hash(String ip) {
        if (isBlank(salt) || isBlank(ip)) {
            return null;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(salt.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(ip.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
