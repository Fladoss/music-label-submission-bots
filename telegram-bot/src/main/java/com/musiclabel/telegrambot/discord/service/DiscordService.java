package com.musiclabel.telegrambot.discord.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.musiclabel.telegrambot.discord.entity.DiscordSubmission;
import com.musiclabel.telegrambot.discord.entity.Status;
import com.musiclabel.telegrambot.discord.repository.DiscordRepository;

import java.util.List;
import java.util.Optional;

@Service
@Transactional("discordTransactionManager")
public class DiscordService {

    private final DiscordRepository discordRepository;

    public DiscordService(DiscordRepository discordRepository) {
        this.discordRepository = discordRepository;
    }

    public void updateDiscordSubmissionStatus(Long ticketId, Status status) {
        DiscordSubmission discordSubmission = discordRepository.findByTicketId(ticketId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        discordSubmission.setStatus(status);

        discordRepository.save(discordSubmission);
    }

    public Optional<DiscordSubmission> findByTicketId(Long ticketId) {
        return discordRepository.findByTicketId(ticketId);
    }

    public Long fetchChannelIdFromDatabase(Long ticketId) {
        DiscordSubmission discordSubmission = discordRepository.findByTicketId(ticketId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return discordSubmission.getChannelId();
    }

    public Optional<List<DiscordSubmission>> findByStatus(Status pending) {
        return discordRepository.findByStatus(pending);
    }

    public void updateRevisionComment(Long ticketId, String revisionComment) {
        DiscordSubmission discordSubmission = discordRepository.findByTicketId(ticketId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        discordSubmission.setRevisionComment(revisionComment);
        discordRepository.save(discordSubmission);
    }
}