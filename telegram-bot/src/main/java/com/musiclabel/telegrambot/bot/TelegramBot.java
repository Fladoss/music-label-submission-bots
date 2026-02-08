package com.musiclabel.telegrambot.bot;

import lombok.extern.slf4j.Slf4j;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.api.methods.pinnedmessages.UnpinChatMessage;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

import com.musiclabel.telegrambot.bot.command.CommandRegex;
import com.musiclabel.telegrambot.bot.command.HelpCommand;
import com.musiclabel.telegrambot.bot.command.UpdateHelpCommand;
import com.musiclabel.telegrambot.service.SubmissionsService;
import com.musiclabel.telegrambot.telegram.entity.TelegramSubmissionPost;
import com.musiclabel.telegrambot.telegram.service.TelegramService;

@Component
@Slf4j
public class TelegramBot extends TelegramLongPollingBot {

    private final SubmissionsService submissionsService;

    private final Long DISCUSSION_CHAT_ID;

    private final Long BOT_ID;

    private final TelegramService telegramService;

    private final HelpCommand helpCommand;

    private final UpdateHelpCommand updateHelpCommand;

    public TelegramBot(@Value("${telegram.bot.token}") String BOT_TOKEN,
            @Value("${telegram.discussion_chat_id}") Long DISCUSSION_CHAT_ID,
            @Value("${telegram.bot.id}") Long BOT_ID,
            SubmissionsService submissionsService,
            TelegramService telegramService,
            HelpCommand helpCommand,
            UpdateHelpCommand updateHelpCommand) {
        super(BOT_TOKEN);
        this.DISCUSSION_CHAT_ID = DISCUSSION_CHAT_ID;
        this.BOT_ID = BOT_ID;
        this.submissionsService = submissionsService;
        this.telegramService = telegramService;
        this.helpCommand = helpCommand;
        this.updateHelpCommand = updateHelpCommand;
    }

    @Override
    public void onUpdateReceived(Update update) {
        // handle messages from the discussion group (where we discuss submissions)
        if (update.hasMessage() && update.getMessage().hasText()
                && update.getMessage().getChatId().equals(DISCUSSION_CHAT_ID)) {
            log.info("Received a message from the discussion group: {}", update.getMessage().getText());
            String postTextPattern = "(?:.*\\n\\n)?🆔 \\d+\\n🔗 .+(\\n.*)*";

            String messageText = update.getMessage().getText();
            Long senderId = update.getMessage().getFrom().getId();

            // handle mirrored messages
            if (messageText.matches(postTextPattern) && senderId.equals(BOT_ID)) {
                Message mirroredMessage = update.getMessage();
                Integer mirroredMessageId = mirroredMessage.getMessageId();
                Long ticketId = submissionsService.extractTicketIdFromPostMessage(mirroredMessage.getText());

                log.info("Received a mirrored bot message in the discussion group: {}; Mirrored message id: {}",
                        mirroredMessage.getText(), mirroredMessageId);

                TelegramSubmissionPost telegramSubmissionPost = telegramService.findByTicketId(ticketId)
                        .orElseThrow(
                                () -> new RuntimeException("No telegram submission post found. (onUpdateReceived)"));

                telegramSubmissionPost.setMirroredMessageId(mirroredMessageId);

                try {
                    telegramService.save(telegramSubmissionPost);
                } catch (Exception e) {
                    log.error("Error saving telegram submission post to DB: {}", e.getMessage());
                }

                submissionsService.updateMessageAfterOperation(telegramSubmissionPost);
                unpinMessage(mirroredMessageId);
                return;
            }

            // handle instant decline with a reply (/insd)
            else if ((messageText.matches(CommandRegex.INSTANT_DECLINE_WITH_REPLY.getRegex())
                    || messageText.matches(CommandRegex.INSTANT_DECLINE_ALIAS_WITH_REPLY.getRegex()))
                    && update.getMessage().isReply()) {
                log.info("Received an instant decline command with a reply!");
                Message repliedMessage = update.getMessage().getReplyToMessage();
                if (repliedMessage.getFrom().getId().equals(BOT_ID)
                        && repliedMessage.getText().matches(postTextPattern)) {
                    log.info("Inside the instant decline check if is a reply to a bot message.");
                    Long ticketId = submissionsService.extractTicketIdFromPostMessage(repliedMessage.getText());
                    submissionsService.handleInstantDecline(ticketId, senderId, messageText.substring(9));
                    return;
                }
            }

            // handle instant decline without a reply (/insd)
            else if (messageText.matches(CommandRegex.INSTANT_DECLINE_WITHOUT_REPLY.getRegex())
                    || messageText.matches(CommandRegex.INSTANT_DECLINE_ALIAS_WITHOUT_REPLY.getRegex())) {
                log.info("Received an instant decline command without a reply!");
                String[] messagePartsToReason = messageText.split(".+ \\d+ ");
                String[] messagePartsToTicketId = messageText.split(" ");
                String reason = messagePartsToReason[1];
                Long ticketId = Long.parseLong(messagePartsToTicketId[1]);
                submissionsService.handleInstantDecline(ticketId, senderId, reason);
                return;
            }

            // handle submission info (/info <ticket_id> or /i <ticket_id>)
            else if (messageText.matches(CommandRegex.INFO_WITHOUT_REPLY.getRegex())
                    || messageText.matches(CommandRegex.INFO_ALIAS_WITHOUT_REPLY.getRegex())) {
                log.info("Received a submission info command!");
                String[] messageParts = messageText.split(".+ ");
                Long ticketId = Long.parseLong(messageParts[1]);
                submissionsService.handleSubmissionInfo(ticketId, senderId);
                return;
            }

            // handle submission info (/info or /i with reply to a message)
            else if ((messageText.matches(CommandRegex.INFO_WITH_REPLY.getRegex())
                    || messageText.matches(CommandRegex.INFO_ALIAS_WITH_REPLY.getRegex()))
                    && update.getMessage().isReply()) {
                log.info("Received a submission info command with reply!");
                Message repliedMessage = update.getMessage().getReplyToMessage();
                if (repliedMessage.getFrom().getId().equals(BOT_ID)
                        && repliedMessage.getText().matches(postTextPattern)) {
                    Long ticketId = submissionsService.extractTicketIdFromPostMessage(repliedMessage.getText());
                    submissionsService.handleSubmissionInfo(ticketId, senderId);
                    return;
                }
            }

            // handle look up for all pending submissions for a specific staff member
            else if (messageText.matches(CommandRegex.PENDING.getRegex())
                    || messageText.matches(CommandRegex.PENDING_ALIAS.getRegex())) {
                log.info("Received a look up for all pending submissions command!");
                submissionsService.handlePendingSubmissions(senderId);
                return;
            }

            // handle approve submission without reply (/approve <ticket_id> <comment> or /a
            // <ticket_id> <comment>)
            else if (messageText.matches(CommandRegex.APPROVE_WITHOUT_REPLY.getRegex())
                    || messageText.matches(CommandRegex.APPROVE_ALIAS_WITHOUT_REPLY.getRegex())) {
                log.info("Received an approve submission command!");
                String comment = messageText.replaceFirst("^\\/(?:approve|a)\\s+\\d+\\s+", "");
                Integer messageId = update.getMessage().getMessageId();

                Pattern pattern = Pattern.compile("\\d+");
                Matcher matcher = pattern.matcher(messageText);

                if (matcher.find()) {
                    Long ticketId = Long.parseLong(matcher.group());
                    submissionsService.handleComment(ticketId, senderId, comment);
                    submissionsService.handleVoteCommand(ticketId, senderId, messageId, "approve");
                    return;
                }
            }

            // handle approve submission with a reply (/approve <comment> or /a <comment>)
            else if ((messageText.matches(CommandRegex.APPROVE_WITH_REPLY.getRegex())
                    || messageText.matches(CommandRegex.APPROVE_ALIAS_WITH_REPLY.getRegex()))
                    && update.getMessage().isReply()) {
                log.info("Received an approve submission command with a reply!");
                Message repliedMessage = update.getMessage().getReplyToMessage();
                if (repliedMessage.getFrom().getId().equals(BOT_ID)
                        && repliedMessage.getText().matches(postTextPattern)) {
                    String comment = messageText.replaceFirst("^\\/(?:approve|a)\\s+", "");
                    Integer messageId = update.getMessage().getMessageId();

                    Long ticketId = submissionsService.extractTicketIdFromPostMessage(repliedMessage.getText());
                    submissionsService.handleComment(ticketId, senderId, comment);
                    submissionsService.handleVoteCommand(ticketId, senderId, messageId, "approve");
                    return;
                }
            }

            // handle decline submission without a reply (/decline <ticket_id> <comment> or
            // /d <ticket_id> <comment>)
            else if (messageText.matches(CommandRegex.DECLINE_WITHOUT_REPLY.getRegex())
                    || messageText.matches(CommandRegex.DECLINE_ALIAS_WITHOUT_REPLY.getRegex())) {
                log.info("Received a decline submission command!");
                String comment = messageText.replaceFirst("^\\/(?:decline|d)\\s+\\d+\\s+", "");
                Integer messageId = update.getMessage().getMessageId();

                Pattern pattern = Pattern.compile("\\d+");
                Matcher matcher = pattern.matcher(messageText);

                if (matcher.find()) {
                    Long ticketId = Long.parseLong(matcher.group());
                    submissionsService.handleComment(ticketId, senderId, comment);
                    submissionsService.handleVoteCommand(ticketId, senderId, messageId, "decline");
                    return;
                }
            }

            // handle decline submission with a reply (/decline <comment> or /d <comment>)
            else if ((messageText.matches(CommandRegex.DECLINE_WITH_REPLY.getRegex())
                    || messageText.matches(CommandRegex.DECLINE_ALIAS_WITH_REPLY.getRegex()))
                    && update.getMessage().isReply()) {
                log.info("Received a decline submission command with a reply!");
                Message repliedMessage = update.getMessage().getReplyToMessage();
                if (repliedMessage.getFrom().getId().equals(BOT_ID)
                        && repliedMessage.getText().matches(postTextPattern)) {
                    String comment = messageText.replaceFirst("^\\/(?:decline|d)\\s+", "");
                    Integer messageId = update.getMessage().getMessageId();

                    Long ticketId = submissionsService.extractTicketIdFromPostMessage(repliedMessage.getText());
                    submissionsService.handleComment(ticketId, senderId, comment);
                    submissionsService.handleVoteCommand(ticketId, senderId, messageId, "decline");
                    return;
                }
            }

            // handle revision submission without a reply (/approve_revision <ticket_id>
            // <comment> or /ar <ticket_id> <comment>)
            else if (messageText.matches(CommandRegex.APPROVE_REVISION_WITHOUT_REPLY.getRegex())
                    || messageText.matches(CommandRegex.APPROVE_REVISION_ALIAS_WITHOUT_REPLY.getRegex())) {
                log.info("Received a revision submission command!");
                String comment = messageText.replaceFirst("^\\/(?:approve_revision|ar)\\s+\\d+\\s+", "");
                Integer messageId = update.getMessage().getMessageId();

                Pattern pattern = Pattern.compile("\\d+");
                Matcher matcher = pattern.matcher(messageText);

                if (matcher.find()) {
                    Long ticketId = Long.parseLong(matcher.group());
                    submissionsService.handleComment(ticketId, senderId, comment);
                    submissionsService.handleVoteCommand(ticketId, senderId, messageId, "approve_revision");
                    return;
                }
            }

            // handle revision submission with a reply (/approve_revision <comment> or /ar
            // <comment>)
            else if ((messageText.matches(CommandRegex.APPROVE_REVISION_WITH_REPLY.getRegex())
                    || messageText.matches(CommandRegex.APPROVE_REVISION_ALIAS_WITH_REPLY.getRegex()))
                    && update.getMessage().isReply()) {
                log.info("Received a revision submission command with a reply!");
                Message repliedMessage = update.getMessage().getReplyToMessage();
                if (repliedMessage.getFrom().getId().equals(BOT_ID)
                        && repliedMessage.getText().matches(postTextPattern)) {
                    String comment = messageText.replaceFirst("^\\/(?:approve_revision|ar)\\s+", "");
                    Integer messageId = update.getMessage().getMessageId();

                    Long ticketId = submissionsService.extractTicketIdFromPostMessage(repliedMessage.getText());
                    submissionsService.handleComment(ticketId, senderId, comment);
                    submissionsService.handleVoteCommand(ticketId, senderId, messageId, "approve_revision");
                    return;
                }
            }

            // handle provide revision without a reply (/provide_revision <ticket_id>
            // <comment> or /pr <ticket_id> <comment>)
            else if (messageText.matches(CommandRegex.PROVIDE_REVISION_WITHOUT_REPLY.getRegex())
                    || messageText.matches(CommandRegex.PROVIDE_REVISION_ALIAS_WITHOUT_REPLY.getRegex())) {
                log.info("Received a provide revision command!");
                String comment = messageText.replaceFirst("^\\/(?:provide_revision|pr)\\s+\\d+\\s+", "");
                log.info("Comment: {}", comment);

                Pattern pattern = Pattern.compile("\\d+");
                Matcher matcher = pattern.matcher(messageText);

                if (matcher.find()) {
                    Long ticketId = Long.parseLong(matcher.group());
                    submissionsService.handleProvideRevisionForSubmission(ticketId, senderId, comment);
                    return;
                }
            }

            // handle provide revision with a reply (/provide_revision <comment> or /pr
            // <comment>)
            else if ((messageText.matches(CommandRegex.PROVIDE_REVISION_WITH_REPLY.getRegex())
                    || messageText.matches(CommandRegex.PROVIDE_REVISION_ALIAS_WITH_REPLY.getRegex()))
                    && update.getMessage().isReply()) {
                log.info("Received a provide revision command with a reply!");
                Message repliedMessage = update.getMessage().getReplyToMessage();
                if (repliedMessage.getFrom().getId().equals(BOT_ID)
                        && repliedMessage.getText().matches(postTextPattern)) {
                    String comment = messageText.replaceFirst("^\\/(?:provide_revision|pr)\\s+", "");
                    Long ticketId = submissionsService.extractTicketIdFromPostMessage(repliedMessage.getText());
                    submissionsService.handleProvideRevisionForSubmission(ticketId, senderId, comment);
                    return;
                }
            }

            // handle help command (/help or /h)
            else if (messageText.matches(CommandRegex.HELP.getRegex())
                    || messageText.matches(CommandRegex.HELP_ALIAS.getRegex())) {
                log.info("Received a help command!");
                helpCommand.handleHelp(senderId, this, DISCUSSION_CHAT_ID);
                return;
            }

            // handle update help command (/update help or /uh)
            else if (messageText.matches(CommandRegex.UPDATE_HELP.getRegex())
                    || messageText.matches(CommandRegex.UPDATE_HELP_ALIAS.getRegex())) {
                log.info("Received an update help command!");
                String newHelpMessage = messageText.replaceFirst("^\\/(?:update help|uh)\\s{1}", "");
                updateHelpCommand.handleUpdateHelp(DISCUSSION_CHAT_ID, newHelpMessage,
                        update.getMessage().getMessageId(), this);
                return;
            }

            // handle comments on submissions
            else if (update.getMessage().isReply()) {
                log.info("Inside the reply check for comments.");
                User repliedUser = update.getMessage().getReplyToMessage().getFrom();

                if (repliedUser.getId().equals(BOT_ID)) {
                    String replyToMessage = update.getMessage().getReplyToMessage().getText();
                    Integer replyToMessageId = update.getMessage().getReplyToMessage().getMessageId();
                    Message message = update.getMessage();
                    Long userId = message.getFrom().getId();
                    String comment = message.getText();

                    log.info("Received a reply to message to a bot from {}; getReplyToMessage > message id: {}", userId,
                            replyToMessageId);

                    Long ticketId = submissionsService.extractTicketIdFromPostMessage(replyToMessage);

                    submissionsService.handleComment(ticketId, userId, comment);
                    return;
                }
            }
            return;
        }

        // handle callback queries
        else if (update.hasCallbackQuery()) {
            log.info("Inside the callback query check.");
            submissionsService.handleCallbackQuery(update.getCallbackQuery());
            return;
        }
    }

    public void unpinMessage(Integer messageId) {
        UnpinChatMessage unpinRequest = new UnpinChatMessage();
        unpinRequest.setChatId(DISCUSSION_CHAT_ID.toString());
        unpinRequest.setMessageId(messageId);
        try {
            execute(unpinRequest);
            log.info("Unpinned message {} in chat {}", messageId, DISCUSSION_CHAT_ID);
        } catch (TelegramApiException e) {
            log.error("Error unpinning message {}: {}", messageId, e.getMessage());
        }
    }

    @Override
    public String getBotUsername() {
        return "@cr_submissions_bot";
    }

    @Override
    public void onRegister() {
        log.info("Bot is registered.");
    }
}
