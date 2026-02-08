package com.musiclabel.telegrambot.discord.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.musiclabel.telegrambot.discord.entity.DiscordSubmission;
import com.musiclabel.telegrambot.discord.entity.Status;

import java.util.List;
import java.util.Optional;

public interface DiscordRepository extends JpaRepository<DiscordSubmission, Long> {
    Optional<DiscordSubmission> findByTicketId(Long ticketId);

    Optional<List<DiscordSubmission>> findByStatus(Status pending);
}
