package com.github.kyanbrix.restapi.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/**
 * Verifies Cloudflare Turnstile tokens server-side.
 * See https://developers.cloudflare.com/turnstile/get-started/server-side-validation/
 */
@Service
public class TurnstileService {

    private static final String VERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify";

    private final RestTemplate restTemplate;
    private final String secret;

    public TurnstileService(RestTemplate restTemplate,
                            @Value("${cloudflare.turnstile.secret:}") String secret) {
        this.restTemplate = restTemplate;
        this.secret = secret;
    }

    public boolean verify(String token, String remoteIp) {
        if (token == null || token.isBlank()) {
            return false;
        }
        if (secret == null || secret.isBlank()) {
            System.out.println("Turnstile secret is not configured (set TURNSTILE_SECRET)");
            return false;
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("secret", secret);
        body.add("response", token);
        if (remoteIp != null && !remoteIp.isBlank()) {
            body.add("remoteip", remoteIp);
        }

        try {
            Map<?, ?> result = restTemplate.postForObject(VERIFY_URL, new HttpEntity<>(body, headers), Map.class);
            boolean success = result != null && Boolean.TRUE.equals(result.get("success"));
            if (!success) {
                System.out.println("Turnstile verification failed: " + (result == null ? "no response" : result.get("error-codes")));
            }
            return success;
        } catch (RestClientException e) {
            System.out.println("Turnstile verification request failed: " + e.getMessage());
            return false;
        }
    }
}
