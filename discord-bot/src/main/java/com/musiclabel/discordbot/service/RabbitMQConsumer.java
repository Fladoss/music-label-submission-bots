package com.musiclabel.discordbot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.musiclabel.discordbot.dto.DiscordSubmissionDTO;
import com.rabbitmq.client.Channel;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Service;
import java.io.IOException;

@Service
@AllArgsConstructor
@Slf4j
public class RabbitMQConsumer {

    private final DiscordBotService discordBotService;

    private final ObjectMapper mapper;

    @RabbitListener(queues = "responses-queue", ackMode = "MANUAL")
    public void receiveDiscordSubmission(String message, Channel channel, @Header(AmqpHeaders.DELIVERY_TAG) long tag) {
        try {
            log.info("Received a message: {}", message);

            // trying to process the message
            processMessage(message);

            // trying to acknowledge the message
            channel.basicAck(tag, false);
        } catch (IOException e) {
            log.error("Failed to process message; trying to requeue. Error message: {}", e.getMessage());

            try {
                // requeue the message with a delay
                channel.basicNack(tag, false, true);
            } catch (IOException e2) {
                log.error("Failed to process message after the requeue. Error message: {}", e.getMessage());
            }
        }
    }

    private void processMessage(String message) {
        try {
            log.info("Processing the message...");

            DiscordSubmissionDTO receivedResponse = mapper.readValue(message, DiscordSubmissionDTO.class);

            discordBotService.sendDecisionToChannelOrArtist(receivedResponse);
        } catch (Exception e) {
            log.error("Caught an error while processing the message: {}", e.getMessage());
        }
    }
}
