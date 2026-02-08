package com.musiclabel.telegrambot.ai.service;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import com.musiclabel.telegrambot.ai.exception.AIServiceUnavailableException;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class AIService {
    private final ChatClient chatClient;
    private static final String AI_SERVICE = "aiService";

    public AIService(ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    @CircuitBreaker(name = AI_SERVICE, fallbackMethod = "fallbackQueryAI")
    public String queryAI(String message) {
        return chatClient.prompt()
                .user(message)
                .call()
                .content();
    }

    private String fallbackQueryAI(String message, Exception ex) {
        log.error("AI service is unavailable. Exception: {}", ex.getMessage());
        throw new AIServiceUnavailableException("AI service is unavailable. Please try again later.", ex);
    }
}