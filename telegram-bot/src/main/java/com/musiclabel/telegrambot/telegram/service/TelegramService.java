package com.musiclabel.telegrambot.telegram.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.musiclabel.telegrambot.telegram.entity.TelegramSubmissionPost;
import com.musiclabel.telegrambot.telegram.repository.TelegramRepository;

import java.util.Optional;

@Service
@Transactional("telegramTransactionManager")
public class TelegramService {

    private final TelegramRepository telegramRepository;

    public TelegramService(TelegramRepository telegramRepository) {
        this.telegramRepository = telegramRepository;
    }

    public Optional<TelegramSubmissionPost> findByTicketId(Long ticketId) {
        return telegramRepository.findByTicketId(ticketId);
    }

    public void deleteByTicketId(Long ticketId) {
        telegramRepository.deleteByTicketId(ticketId);
    }

    public TelegramSubmissionPost save(TelegramSubmissionPost telegramSubmissionPost) {
        return telegramRepository.save(telegramSubmissionPost);
    }

    public void delete(TelegramSubmissionPost telegramSubmissionPost) {
        telegramRepository.delete(telegramSubmissionPost);
    }
}