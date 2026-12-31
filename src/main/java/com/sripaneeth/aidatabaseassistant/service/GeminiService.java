package com.sripaneeth.aidatabaseassistant.service;

import com.google.genai.Client;
import com.google.genai.types.GenerateContentResponse;
import com.sripaneeth.aidatabaseassistant.exception.GeminiServiceException;
import org.springframework.stereotype.Service;

@Service
public class GeminiService {

    private final Client client;

    public GeminiService() {
        this.client = new Client();
    }

    public String generateResponse(String prompt) {
        return generateResponse(prompt, "LLM request");
    }

    public String generateResponse(String prompt, String stageName) {
        try {
            GenerateContentResponse response =
                    client.models.generateContent(
                            "gemini-3.1-flash-lite",
                            prompt,
                            null
                    );

            return response.text();
        } catch (Exception e) {
            throw new GeminiServiceException(
                    "Failed to generate response using Gemini during stage: " + stageName,
                    e
            );
        }
    }
}