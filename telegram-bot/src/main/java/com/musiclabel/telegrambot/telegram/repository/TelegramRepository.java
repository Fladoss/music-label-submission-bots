package com.musiclabel.telegrambot.telegram.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.musiclabel.telegrambot.telegram.entity.TelegramSubmissionPost;

import java.util.Optional;

public interface TelegramRepository extends JpaRepository<TelegramSubmissionPost, Long> {
    Optional<TelegramSubmissionPost> findByTicketId(Long ticketId);

    void deleteByTicketId(Long ticketId);
}
