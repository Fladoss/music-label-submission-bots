package com.musiclabel.telegrambot.bot.command;

import lombok.extern.slf4j.Slf4j;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

import com.musiclabel.telegrambot.bot.TelegramBot;

@Slf4j
@Component
public class HelpCommand {

    // TODO: scan the file for the help message

    private static String helpMessage = """
            Список команд

            > Получить этот список
                - /help
                - /h

            > Мгновенный деклайн
            С ответом на сообщение:
                - /instadecline [комментарий]
                - /insd [комментарий]
            Без ответа:
                - /instadecline <t_id> <comment>
                - /insd <t_id> <comment>

            > Информация о конкретном сабмите
            С ответом на сообщение:
                - /info
                - /i
            Без ответа:
                - /info <t_id>
                - /i <t_id>

            > Список всех сабов, которые ждут комментария и/или голоса (отправитель команды)
                - /pending
                - /p

            > Проголосовать за
            С ответом на сообщение:
                - /a <comment>
                - /approve <comment>
            Без ответа:
                - /a <t_id> <comment>
                - /approve <t_id> <comment>

            > Проголосовать против
            С ответом на сообщение:
                - /d <comment>
                - /decline <comment>
            Без ответа:
                - /d <t_id> <comment>
                - /decline <t_id> <comment>
            """;

    public void handleHelp(Long senderId, TelegramBot bot, Long discussionChatId) {
        log.info("Received a help command!");
        SendMessage sendMessage = new SendMessage();
        sendMessage.setChatId(discussionChatId.toString());
        sendMessage.setText(getHelpMessage());

        try {
            bot.execute(sendMessage);
        } catch (TelegramApiException e) {
            log.error("Error sending message: {}", e.getMessage());
        }
    }

    public static String getHelpMessage() {
        return helpMessage;
    }

    public static void setHelpMessage(String helpMessage) {
        HelpCommand.helpMessage = helpMessage;
    }
}
