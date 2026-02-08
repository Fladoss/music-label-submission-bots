package com.musiclabel.discordbot.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.musiclabel.discordbot.entity.DiscordSubmission;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
@AllArgsConstructor
@Slf4j
public class RabbitMQProducer {

    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public void sendDiscordSubmissionToTelegramBot(String exchange, String routingKey,
            DiscordSubmission discordSubmission) {
        try {
            String discordSubmissionAsJson = objectMapper.writeValueAsString(discordSubmission);

            rabbitTemplate.convertAndSend(
                    exchange,
                    routingKey,
                    discordSubmissionAsJson,
                    m -> {
                        m.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                        return m;
                    });

            log.info("Sent discord submission to Telegram Bot: {}", discordSubmissionAsJson);
        } catch (AmqpException | JsonProcessingException e) {
            log.error(e.getMessage(), e);
            // TODO make fallback
        }
    }
}
