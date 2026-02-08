package com.musiclabel.telegrambot.bot.command;

import lombok.extern.slf4j.Slf4j;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

import com.musiclabel.telegrambot.bot.TelegramBot;

@Slf4j
@Component
public class UpdateHelpCommand {

    public void handleUpdateHelp(Long discussionChatId, String newHelpMessage, Integer messageId, TelegramBot bot) {
        log.info("Received an update help command!");

        HelpCommand.setHelpMessage(newHelpMessage);
        log.info("New help message: {}", HelpCommand.getHelpMessage());

        SendMessage sendMessage = new SendMessage();
        sendMessage.setChatId(discussionChatId.toString());
        sendMessage.setReplyToMessageId(messageId);
        sendMessage.setText("✅ Список команд обновлен.");

        try {
            bot.execute(sendMessage);
        } catch (TelegramApiException e) {
            log.error("Error sending message: {}", e.getMessage());
        }
    }
}
