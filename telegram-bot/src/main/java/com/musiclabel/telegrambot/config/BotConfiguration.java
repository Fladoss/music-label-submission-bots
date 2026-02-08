package com.musiclabel.telegrambot.config;

import lombok.AllArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;

import com.musiclabel.telegrambot.bot.TelegramBot;

@Configuration
@AllArgsConstructor
public class BotConfiguration {

    private TelegramBot bot;

    // init bot
    @Bean
    TelegramBotsApi telegramBotsApi() throws TelegramApiException {
        TelegramBotsApi telegramBotsApi = new TelegramBotsApi(DefaultBotSession.class);
        telegramBotsApi.registerBot(bot);

        return new TelegramBotsApi(DefaultBotSession.class);
    }
}
