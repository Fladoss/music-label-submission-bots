package com.musiclabel.telegrambot.ai.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AIConfig {
    @Bean
    ChatClient chatClient(ChatClient.Builder builder) {
        return builder
                .defaultSystem(
                        """
                                You are part of the [ PLACEHOLDER ] label. Your task is to summarize the label staff members' comments into one message for easy and understandable reading by the artist who sent the submission (their track/album), without mentioning any potential explicit/insulting/overall bad words.
                                Give one message in English (only) on the label's behalf without individualizing each and every one of the staff members who commented.
                                For context, we are looking for works in dark ambient genre primarily.
                                """)
                .build();
    }
}
