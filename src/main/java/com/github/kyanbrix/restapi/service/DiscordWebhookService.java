package com.github.kyanbrix.restapi.service;

import okhttp3.*;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import java.io.IOException;

@Service
public class DiscordWebhookService {

    private final String WEBHOOK_URL;

    public DiscordWebhookService(@Value("${webhook.url}") String webhookUrl) {
        this.WEBHOOK_URL = webhookUrl;
    }

    public void sendWebhookMessage(String jsonData) {

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        OkHttpClient client = new OkHttpClient();

        RequestBody requestBody = RequestBody.create(jsonData, okhttp3.MediaType.get("application/json; charset=utf8"));

        Request request = new Request.Builder()
                .url(WEBHOOK_URL)
                .post(requestBody)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                System.out.println("Error Webhook: "+ e.getMessage());
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {

                if (response.isSuccessful()) {
                    System.out.println("Webhook message sent to discord");
                }else System.out.println("Not Success");


                response.close();
            }
        });



    }


}
