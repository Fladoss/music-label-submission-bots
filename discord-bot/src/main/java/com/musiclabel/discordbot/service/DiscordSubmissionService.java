package com.musiclabel.discordbot.service;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import java.util.List;
import org.springframework.stereotype.Service;

import com.musiclabel.discordbot.entity.DiscordSubmission;
import com.musiclabel.discordbot.entity.Status;
import com.musiclabel.discordbot.repository.DiscordSubmissionRepository;

@Service
@AllArgsConstructor
@Slf4j
public class DiscordSubmissionService {

    private final DiscordSubmissionRepository discordSubmissionRepository;

    public DiscordSubmission saveDiscordSubmission(DiscordSubmission discordSubmission) {
        return discordSubmissionRepository.save(discordSubmission);
    }

    public DiscordSubmission updateDiscordSubmission(DiscordSubmission discordSubmission) {
        return discordSubmissionRepository.save(discordSubmission);
    }

    public void deleteDiscordSubmission(DiscordSubmission discordSubmission) {
        discordSubmissionRepository.delete(discordSubmission);
    }

    public DiscordSubmission getDiscordSubmissionById(Long id) {
        return discordSubmissionRepository.findById(id).orElse(null);
    }

    public List<DiscordSubmission> getAllDiscordSubmissions() {
        return discordSubmissionRepository.findAll();
    }

    public List<DiscordSubmission> getDiscordSubmissionsByStatus(Status status) {
        return discordSubmissionRepository.findByStatus(status);
    }

    public void updateDiscordSubmissionStatus(Long ticketId, Status status) {
        DiscordSubmission discordSubmission = getDiscordSubmissionById(ticketId);
        discordSubmission.setStatus(status);
        updateDiscordSubmission(discordSubmission);
    }
}
