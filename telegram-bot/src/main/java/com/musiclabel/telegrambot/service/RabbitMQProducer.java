package com.musiclabel.telegrambot.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.musiclabel.telegrambot.discord.dto.DiscordSubmissionDTO;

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

    public void sendSubmissionDecisionToDiscord(String exchange, String routingKey,
            DiscordSubmissionDTO discordSubmissionDTO) {
        try {
            String discordSubmissionDTOAsJson = objectMapper.writeValueAsString(discordSubmissionDTO);

            rabbitTemplate.convertAndSend(
                    exchange,
                    routingKey,
                    discordSubmissionDTOAsJson,
                    m -> {
                        m.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                        return m;
                    });

            log.info("Sent decision discord submission to Discord Bot: {}", discordSubmissionDTOAsJson);
        } catch (AmqpException | JsonProcessingException e) {
            log.error(e.getMessage(), e);
            // TODO make fallback
        }
    }
}
