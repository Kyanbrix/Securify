package com.github.kyanbrix.restapi.controllers;


import com.github.kyanbrix.restapi.DiscordUserModel;
import com.github.kyanbrix.restapi.GuildResource;
import com.github.kyanbrix.restapi.MemberResource;
import com.github.kyanbrix.restapi.TokenResponse;
import com.github.kyanbrix.restapi.service.DiscordWebhookService;
import com.github.kyanbrix.restapi.service.TokenService;
import com.github.kyanbrix.restapi.service.AltDetectionService;
import com.github.kyanbrix.restapi.service.TurnstileService;
import com.github.kyanbrix.restapi.utils.ClientIp;
import com.github.kyanbrix.restapi.utils.Constant;
import com.github.kyanbrix.restapi.utils.IpHasher;
import com.github.kyanbrix.restapi.utils.MachineSpecs;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import okhttp3.*;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/auth/discord")
public class DiscordAuthController {



    @Value("${client.id}")
    private String CLIENT_ID;

    @Value("${client.secret}")
    private String CLIENT_SECRET;

    @Value("${bot.token}")
    private String TOKEN;

    @Value("${discord.token.url}")
    private String TOKEN_URL;

    @Value("${discord.auth.url}")
    private String AUTHORIZE_URL;

    /**
     * The redirect_uri inside Constant.REDIRECT_URI. Discord requires the token exchange
     * to send exactly the same value, so it is read from the constant instead of set twice.
     */
    private static final String REDIRECT_URI = URLDecoder.decode(
            UriComponentsBuilder.fromUriString(Constant.REDIRECT_URI).build().getQueryParams().getFirst("redirect_uri"),
            StandardCharsets.UTF_8);



    @Autowired
    private TokenService tokenService;

    @Autowired
    private DiscordWebhookService webhookService;

    @Autowired
    private TurnstileService turnstileService;

    @Autowired
    private AltDetectionService altDetectionService;

    @Autowired
    private IpHasher ipHasher;

    /** Proxy header holding the real client IP (e.g. CF-Connecting-IP); empty = use the connection address. */
    @Value("${alt-check.client-ip-header:}")
    private String clientIpHeader;

    /** Session keys for the FingerprintJS visitor ID and machine specs, carried from /login to /redirect. */
    private static final String VISITOR_ID_SESSION_KEY = "fp";
    private static final String SPECS_SESSION_KEY = "specs";

    @Value("${guild.id}")
    private String GUILD_ID;

    /** Role given to members once they pass verification. */
    @Value("${role.verified.id}")
    private String VERIFIED_ROLE_ID;

    /** Members holding any of these roles are treated as already verified. */
    @Value("${role.already-verified.ids}")
    private List<String> ALREADY_VERIFIED_ROLE_IDS;

    private static final String DISCORD_URL_BASE = "https://discord.com/api/v10";



    @GetMapping("/login")
    public void login(@RequestParam(value = "cf-token", required = false) String turnstileToken,
                      @RequestParam(value = "fp", required = false) String visitorId,
                      @RequestParam(value = "specs", required = false) String specs,
                      HttpServletRequest request,
                      HttpSession session,
                      HttpServletResponse response) throws IOException {

        // Cloudflare passes the real visitor IP in this header when proxied; it's optional for siteverify.
        String clientIp = request.getHeader("CF-Connecting-IP");

        if (!turnstileService.verify(turnstileToken, clientIp)) {
            response.sendRedirect("/verify?error=turnstile_failed");
            return;
        }

        // Kept until the OAuth callback; AltDetectionService validates the value before using it.
        if (visitorId != null) {
            session.setAttribute(VISITOR_ID_SESSION_KEY, visitorId);
        } else {
            session.removeAttribute(VISITOR_ID_SESSION_KEY);
        }

        String cleanSpecs = MachineSpecs.sanitize(specs);
        if (cleanSpecs != null) {
            session.setAttribute(SPECS_SESSION_KEY, cleanSpecs);
        } else {
            session.removeAttribute(SPECS_SESSION_KEY);
        }

        response.sendRedirect(Constant.REDIRECT_URI);
    }

    @GetMapping("/redirect")
    public void callback(@RequestParam(value = "code", required = false) String code,@RequestParam(value = "error",required = false) String error, HttpServletRequest request, HttpSession session, HttpServletResponse response) {

        String visitorId = (String) session.getAttribute(VISITOR_ID_SESSION_KEY);
        String specs = (String) session.getAttribute(SPECS_SESSION_KEY);
        session.removeAttribute(VISITOR_ID_SESSION_KEY);
        session.removeAttribute(SPECS_SESSION_KEY);

        try {

            if (error != null) {

                if (error.equals("access_denied")) {
                    response.sendRedirect("/cancel-login.html");
                } else {
                    response.sendRedirect("/verify?error=auth_failed");
                }

                return;
            }


            TokenResponse tokenResponse = exchangeCodeForToken(code);

            DiscordUserModel userModel = getDiscordUserModel(tokenResponse.getAccess_token());

            if (isUserIfAdmin(userModel.getId())) {

                System.out.println("User is an Admin");
                tokenService.revokeToken(tokenResponse.getAccess_token());
                response.sendRedirect("/admin-prompt.html?guild=" + GUILD_ID);
                return;

            } else if (isUserIfAlreadyVerified(userModel.getId())) {

                System.out.println("User is already verified");
                tokenService.revokeToken(tokenResponse.getAccess_token());
                response.sendRedirect("/user-verified-prompt.html?guild=" + GUILD_ID);

                return;
            }


            validateMember(userModel.getId(),tokenResponse.getAccess_token(),userModel.getUsername(),userModel.getAvatar());

            // Flag possible alt accounts to staff; never blocks verification.
            try {
                altDetectionService.recordVerification(userModel.getId(), userModel.getUsername(), visitorId,
                        ipHasher.hash(ClientIp.resolve(request, clientIpHeader)), specs);
            } catch (Exception e) {
                System.out.println("Alt detection failed: " + e.getMessage());
            }

            String verifiedUrl = UriComponentsBuilder.fromPath("/verified.html")
                    .queryParam("username", userModel.getUsername())
                    .queryParam("id", userModel.getId())
                    .queryParam("guild", GUILD_ID)
                    .queryParam("avatar", String.format("https://cdn.discordapp.com/avatars/%s/%s.png?size=64",userModel.getId(),userModel.getAvatar()))
                    .encode()
                    .build()
                    .toUriString();


            response.sendRedirect(verifiedUrl);

        }catch (Exception e) {

            System.out.println(e.getMessage());

            try {
                if (!response.isCommitted()) response.sendRedirect("/verify?error=auth_failed");
            } catch (IOException ignored) {
            }
        }

    }



    private TokenResponse exchangeCodeForToken(String code) {


        RestTemplate restTemplate = new RestTemplate();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("client_id", CLIENT_ID);
        body.add("client_secret", CLIENT_SECRET);
        body.add("grant_type", "authorization_code");
        body.add("code", code);
        body.add("redirect_uri", REDIRECT_URI);

        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(body, headers);

        return restTemplate.postForObject(TOKEN_URL,request, TokenResponse.class);

    }

    private DiscordUserModel getDiscordUserModel(String accessToken) {

        RestTemplate restTemplate = new RestTemplate();


        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);

        HttpEntity<String> request = new HttpEntity<>(headers);


        ResponseEntity<DiscordUserModel> response = restTemplate.exchange(
                "https://discord.com/api/users/@me",
                HttpMethod.GET,
                request,
                DiscordUserModel.class
        );


        return response.getBody();

    }

    private void addRoleToMember(String userId, String access_token,String userName,String user_avatar) {

        String url = String.format("%s/guilds/%s/members/%s/roles/%s",DISCORD_URL_BASE,GUILD_ID,userId,VERIFIED_ROLE_ID);

        final String AVATAR_URL = String.format("https://cdn.discordapp.com/avatars/%s/%s.png",userId,user_avatar);


        RestTemplate restTemplate = new RestTemplate();

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization","Bot " + TOKEN);
        headers.setContentType(MediaType.APPLICATION_JSON);


        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("access_token",access_token);
        requestBody.put("roles",VERIFIED_ROLE_ID);

        HttpEntity<Map<String,Object>> req = new HttpEntity<>(requestBody,headers);

        ResponseEntity<String> response = restTemplate.exchange(
                url,
                HttpMethod.PUT,
                req,
                String.class
        );

        if (response.getStatusCode().is2xxSuccessful()) {
            System.out.println("Successfully added a role to user");
        }

    }


    public void addMemberToGuild(String userId, String access_token, String userName, String user_avatar) {
        String url = String.format("%s/guilds/%s/members/%s",DISCORD_URL_BASE,GUILD_ID,userId);

        RestTemplate restTemplate = new RestTemplate();

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization","Bot " + TOKEN);
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, String> requestBody = new HashMap<>();
        requestBody.put("access_token",access_token);


        HttpEntity<Map<String, String>> request = new HttpEntity<>(requestBody,headers);

        ResponseEntity<String> response = restTemplate.exchange(
                url,
                HttpMethod.PUT,
                request,
                String.class
        );

        if (response.getStatusCode().is2xxSuccessful()) {
            System.out.println("Successfully added a member to the guild");
            addRoleToMember(userId,access_token,userName,user_avatar);
            sendWebhookMessageToDiscord(userId,userName,user_avatar);
        }else System.out.println("Cannot add user to the guild");

    }



    private void validateMember(String userId, String access_token, String userName, String avatar) {

        OkHttpClient client = new OkHttpClient();

        Request request = new Request.Builder()
                .url(String.format("%s/guilds/%s/members/%s",DISCORD_URL_BASE,GUILD_ID,userId))
                .header("Authorization","Bot "+TOKEN)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {

                System.out.println("Failed Request: "+ e.getMessage());
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {

                if (response.code() != 404) {
                    addRoleToMember(userId,access_token,userName,avatar);
                    sendWebhookMessageToDiscord(userId,userName,avatar);

                }else addMemberToGuild(userId,access_token,userName,avatar);


                tokenService.revokeToken(access_token);

                response.close();

            }
        });

    }


    private void sendWebhookMessageToDiscord(String userId, String userName, String user_avatar) {


        final String AVATAR_URL = String.format("https://cdn.discordapp.com/avatars/%s/%s.png",userId,user_avatar);

        Map<String, Object> data = getEmbed(userId, userName, AVATAR_URL);

        Gson gson = new GsonBuilder().serializeNulls().setPrettyPrinting().create();

        String json = gson.toJson(data);

        webhookService.sendWebhookMessage(json);


    }

    private static @NonNull Map<String, Object> getEmbed(String userId, String userName, String AVATAR_URL) {

        Map<String, Object> author = new HashMap<>();
        author.put("name", userName);
        author.put("icon_url", AVATAR_URL);


        Map<String, Object> firstEmbed = new HashMap<>();
        firstEmbed.put("description",String.format("<@%s> has joined the server", userId));
        firstEmbed.put("author",author);
        firstEmbed.put("color","15314480");


        List<Map<String, Object>> embeds = new ArrayList<>();
        embeds.add(firstEmbed);


        Map<String, Object> jsonBody = new HashMap<>();
        jsonBody.put("embeds",embeds);
        jsonBody.put("content",null);

        return jsonBody;
    }


    private boolean isUserIfAdmin(String userId) {

        OkHttpClient client = new OkHttpClient();


        Request request = new Request.Builder()
            .url(DISCORD_URL_BASE+"/guilds/"+GUILD_ID)
                .addHeader("Authorization","Bot "+ TOKEN)
                .addHeader("Content-Type","application/json")

                .build();

        try (Response rs = client.newCall(request).execute()) {

            if (rs.isSuccessful()) {
                String data = rs.body().string();
                Gson gson = new Gson();

                GuildResource guildResource = gson.fromJson(data, GuildResource.class);

                return (userId.equals(guildResource.owner_id));

            }else {
                System.out.println("Response unsuccessful "+ rs.body());
                return false;
            }

        }catch (IOException e) {
            e.printStackTrace();
        }

        return false;


    }

    private boolean isUserIfAlreadyVerified(String userId) {

        OkHttpClient client = new OkHttpClient();

        Request request = new Request.Builder()
                .url(String.format("%s/guilds/%s/members/%s",DISCORD_URL_BASE,GUILD_ID,userId))
                .addHeader("Authorization","Bot "+TOKEN)
                .get()
                .build();

        try(Response response = client.newCall(request).execute()) {

            if (response.isSuccessful()) {

                Gson gson = new Gson();

                String data = response.body().string();

                MemberResource memberResource = gson.fromJson(data, MemberResource.class);

                return memberResource.roles.stream().anyMatch(ALREADY_VERIFIED_ROLE_IDS::contains);

            }

        }catch (IOException e) {
            e.printStackTrace();
        }

        return false;

    }







}
