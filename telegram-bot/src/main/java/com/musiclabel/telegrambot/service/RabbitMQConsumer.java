package com.musiclabel.telegrambot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.musiclabel.telegrambot.discord.entity.DiscordSubmission;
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

    private final SubmissionsService submissionsService;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = "submissions-queue", ackMode = "MANUAL")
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

            DiscordSubmission receivedSubmission = objectMapper.readValue(message, DiscordSubmission.class);

            Long ticketId = receivedSubmission.getTicketId();
            String link = receivedSubmission.getLink();
            String description = receivedSubmission.getDescription();

            StringBuilder postMessage = new StringBuilder();
            postMessage.append("🆔 ").append(ticketId).append("\n");
            postMessage.append("🔗 ").append(link).append("\n");
            postMessage.append("👤 ").append(receivedSubmission.getArtistName()).append("\n");
            postMessage.append("💿 ").append(receivedSubmission.getReleaseTitle()).append("\n");

            if (!description.isEmpty()) {
                postMessage.append("📝 ").append(description).append("\n");
            }

            log.info("About to call publishSubmission for ticketId = {}", ticketId);
            submissionsService.publishSubmission(postMessage.toString(), ticketId);
        } catch (Exception e) {
            log.error("Caught an error while processing the message: {}", e.getMessage());
        }
    }
}
