package com.github.kyanbrix.restapi.controllers;


import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.Map;

@Controller
public class LoginController {

    @Value("${cloudflare.turnstile.site-key:}")
    private String turnstileSiteKey;

    /** The Turnstile site key is public; login.html reads it from here so it can live in .env. */
    @GetMapping("/config/turnstile")
    @ResponseBody
    public Map<String, String> turnstileConfig() {
        return Map.of("siteKey", turnstileSiteKey);
    }


    @GetMapping("/")
    public String verificationPage() {return "welcome.html";}

    @GetMapping("/verify")
    public String welcomePage() {
        return "login.html";
    }

}
