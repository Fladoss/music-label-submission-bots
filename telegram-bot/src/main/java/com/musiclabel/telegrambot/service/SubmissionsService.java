package com.musiclabel.telegrambot.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.reactive.function.client.WebClient;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

import com.musiclabel.telegrambot.ai.exception.AIServiceUnavailableException;
import com.musiclabel.telegrambot.ai.service.AIService;
import com.musiclabel.telegrambot.bot.TelegramBot;
import com.musiclabel.telegrambot.discord.dto.DiscordSubmissionDTO;
import com.musiclabel.telegrambot.discord.entity.DiscordSubmission;
import com.musiclabel.telegrambot.discord.entity.Status;
import com.musiclabel.telegrambot.discord.service.DiscordService;
import com.musiclabel.telegrambot.telegram.entity.Comment;
import com.musiclabel.telegrambot.telegram.entity.TelegramSubmissionPost;
import com.musiclabel.telegrambot.telegram.entity.Vote;
import com.musiclabel.telegrambot.telegram.service.TelegramService;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.time.Duration;

@Service
@Slf4j
public class SubmissionsService {

    private final String CHANNEL_ID;
    private final String GROUP_ID;
    private final String DISCUSSION_CHAT_ID;
    private final int requiredVoteCountToDecide;
    private final Map<Long, String> staffMembers = new HashMap<>();

    private final TelegramBot bot;

    private final DiscordService discordService;

    private final TelegramService telegramService;

    private final AIService aiService;

    private final RabbitMQProducer producer;

    private final WebClient.Builder webClient;

    public SubmissionsService(
            @Value("${telegram.channel_id}") String CHANNEL_ID,
            @Value("${telegram.group_id}") String GROUP_ID,
            @Value("${telegram.discussion_chat_id}") String DISCUSSION_CHAT_ID,
            @Value("${telegram.required_vote_count_to_decide}") int requiredVoteCountToDecide,
            @Value("${telegram.staff1_id}") Long staff1Id,
            @Value("${telegram.staff2_id}") Long staff2Id,
            @Value("${telegram.staff3_id}") Long staff3Id,
            @Lazy TelegramBot bot,
            DiscordService discordService,
            TelegramService telegramService,
            AIService aiService,
            @Lazy RabbitMQProducer producer,
            @Lazy WebClient.Builder webClient) {
        this.CHANNEL_ID = CHANNEL_ID;
        this.GROUP_ID = GROUP_ID;
        this.DISCUSSION_CHAT_ID = DISCUSSION_CHAT_ID;
        this.requiredVoteCountToDecide = requiredVoteCountToDecide;
        this.bot = bot;
        this.discordService = discordService;
        this.telegramService = telegramService;
        this.aiService = aiService;
        this.producer = producer;
        this.webClient = webClient;

        this.staffMembers.put(staff1Id, "Staff_1");
        this.staffMembers.put(staff2Id, "Staff_2");
        this.staffMembers.put(staff3Id, "Staff_3");
    }

    @Transactional("telegramTransactionManager")
    public void publishSubmission(String compiledMessageForTelegramPost, Long ticketId) {
        log.info("Entered publishSubmission for ticketId {}", ticketId);

        Optional<TelegramSubmissionPost> existingPost = telegramService.findByTicketId(ticketId);
        if (existingPost.isPresent()) {
            log.info("Submission with ticketId {} already exists, skipping publication", ticketId);
            return;
        }

        SendMessage message = SendMessage.builder()
                .text(compiledMessageForTelegramPost)
                .chatId(CHANNEL_ID)
                .replyMarkup(createInlineKeyboard(0, 0, 0, null)) // First init of the post with default values
                .build();

        try {
            Integer executeAndGetMessageId = bot.execute(message).getMessageId(); // Sending our message object to user

            TelegramSubmissionPost telegramSubmissionPost = TelegramSubmissionPost.builder()
                    .ticketId(ticketId)
                    .messageId(executeAndGetMessageId)
                    .text(compiledMessageForTelegramPost)
                    .reminderSentAt40Percent(false)
                    .reminderSentAt80Percent(false)
                    .build();

            log.info("Saving telegram submission post to DB: {}", telegramSubmissionPost.toString());

            TelegramSubmissionPost savedPost = telegramService.save(telegramSubmissionPost);
            log.info("Successfully saved telegram submission post with ID: {}", savedPost.getId());
        } catch (TelegramApiException e) {
            log.error("Error posting the message: {}", e.getMessage());
        } catch (Exception e) {
            log.error("Unknown error when posting the message: {}", e.getMessage());
        }
    }

    // Reminding staff to vote. 2 reminders total in 7 days.
    private void sendReminder(Long ticketId, Integer messageId) {
        TelegramSubmissionPost telegramSubmissionPost = telegramService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No telegram submission post found for ticketId: " + ticketId));

        List<Vote> votes = telegramSubmissionPost.getVotes();

        log.info("telegramSubmissionPost object: {}", telegramSubmissionPost);

        StringBuilder sb = new StringBuilder("⏰ Напоминание проголосовать за тикет с 🆔 " + ticketId + ": ");

        if (votes.isEmpty()) {
            log.info("Votes are null. No one has voted yet.");

            for (Long staffMemberId : staffMembers.keySet()) {
                createReminderMessage(sb, staffMemberId);
            }
        } else {
            log.info("Votes are not null. Some users have voted:");
            votes.forEach(vote -> log.info("Vote: userId={}, decision={}", vote.getUserId(), vote.getDecision()));

            for (Long staffMemberId : staffMembers.keySet()) {
                boolean hasVoted = votes.stream()
                        .anyMatch(vote -> vote.getUserId().equals(staffMemberId));
                if (!hasVoted) {
                    createReminderMessage(sb, staffMemberId);
                }
            }
        }

        DiscordSubmission discordSubmission = discordService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No discord submission found for ticketId: " + ticketId));

        sb.delete(sb.length() - 2, sb.length()); // clear the last ','
        sb.append("\n\n🔗 " + generateSubmissionLink(telegramSubmissionPost));

        Duration timeUntilDeadline = Duration.between(LocalDateTime.now(), discordSubmission.getDeadline());
        long days = timeUntilDeadline.toDays();
        long hours = timeUntilDeadline.toHoursPart();
        long minutes = timeUntilDeadline.toMinutesPart();

        sb.append("\n\n⌛ ")
                .append(days).append(" д. ")
                .append(hours).append(" ч. ")
                .append(minutes).append(" мин.\n");

        log.info("Compiled result for reminding: {}", sb);

        SendMessage message = new SendMessage();
        message.setChatId(GROUP_ID);
        message.setText(String.valueOf(sb));
        message.enableHtml(true);

        try {
            bot.execute(message);
        } catch (TelegramApiException e) {
            log.error("Error sending the reminder: {}. Full stack trace: {}", e.getMessage(), e.getStackTrace());
        }
    }

    private synchronized void createReminderMessage(StringBuilder sb, Long userInUsers) {
        log.info("Creating reminder message for user with id: {}", userInUsers);
        for (Long staffMemberId : staffMembers.keySet()) {
            if (staffMemberId.equals(userInUsers)) {
                log.info("Appending user with id: {} to the reminder message", staffMemberId);
                sb.append("<a href=\"tg://user?id=%d\">%s</a>".formatted(staffMemberId,
                        staffMembers.get(staffMemberId))).append(", ");
            }
        }
    }

    public void decideSubmission(Long ticketId, int approveCount, int declineCount, int approveRevisionCount) {
        if (approveCount > declineCount && approveRevisionCount == 0) {
            approveSubmission(ticketId); // Send decision to Discord channel
        } else if (approveCount + approveRevisionCount > declineCount) {
            // todo maybe in the future we ask take not one message but more and then
            // compile the revision message with AI
            approveRevisionSubmission(ticketId); // Send decision to Discord channel
        } else {
            declineSubmission(ticketId, Status.DECLINED);
        }
    }

    private void approveRevisionSubmission(Long ticketId) {
        log.info("Submission with Ticket ID {} was approved with revision.", ticketId);

        discordService.updateDiscordSubmissionStatus(ticketId, Status.APPROVED_REVISION);

        updateMessageAfterDeciding(ticketId, "approved_revision");

        DiscordSubmission discordSubmission = discordService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No discord submission found for ticketId: " + ticketId));

        DiscordSubmissionDTO discordSubmissionDTO = DiscordSubmissionDTO.builder()
                .ticketId(ticketId)
                .artistId(discordSubmission.getArtistId())
                .status(Status.APPROVED_REVISION)
                .channelId(discordSubmission.getChannelId())
                .build();

        notifyDiscord(discordSubmissionDTO);
        log.info("Sent the approve revision decision to Discord.");
    }

    public void approveSubmission(Long ticketId) {
        log.info("Submission with Ticket ID {} was approved.", ticketId);

        discordService.updateDiscordSubmissionStatus(ticketId, Status.APPROVED);

        updateMessageAfterDeciding(ticketId, "approved");

        DiscordSubmission discordSubmission = discordService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No discord submission found for ticketId: " + ticketId));

        DiscordSubmissionDTO discordSubmissionDTO = DiscordSubmissionDTO.builder()
                .ticketId(ticketId)
                .artistId(discordSubmission.getArtistId())
                .status(Status.APPROVED)
                .channelId(discordSubmission.getChannelId())
                .build();

        notifyDiscord(discordSubmissionDTO);
        log.info("Sent the approve decision to Discord.");
    }

    public void declineSubmission(Long ticketId, Status status) {
        log.info("Submission with Ticket ID {} was declined.", ticketId);

        String aiSummary;
        try {
            aiSummary = processAISummary(ticketId);
        } catch (AIServiceUnavailableException e) {
            log.error("AI service failed during decline for ticketId: {}", ticketId);
            // Notify staff about the failure. no rollback needed since we haven't changed
            // anything yet
            SendMessage errorMessage = SendMessage.builder()
                    .chatId(DISCUSSION_CHAT_ID)
                    .text("⚠️ ИИ-сервис недоступен. Отказ отменён для сабмита с 🆔 " + ticketId + ". Попробуйте позже.")
                    .build();
            try {
                bot.execute(errorMessage);
            } catch (TelegramApiException ex) {
                log.error("Error sending AI failure notification: {}", ex.getMessage());
            }
            return;
        }

        // AI succeeded, now proceed with DB updates
        discordService.updateDiscordSubmissionStatus(ticketId, status);
        updateMessageAfterDeciding(ticketId, "declined");

        DiscordSubmission discordSubmission = discordService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No discord submission found for ticketId: " + ticketId));

        DiscordSubmissionDTO discordSubmissionDTO = DiscordSubmissionDTO.builder()
                .ticketId(ticketId)
                .artistId(discordSubmission.getArtistId())
                .status(Status.DECLINED)
                .channelId(discordSubmission.getChannelId())
                .aiSummary(aiSummary)
                .link(discordSubmission.getLink())
                .build();

        notifyDiscord(discordSubmissionDTO);
        log.info("Sent the decline decision to Discord.");
    }

    private void provideRevisionForSubmission(DiscordSubmission discordSubmission) {
        log.info("Submission with Ticket ID {} was provided with revision.", discordSubmission.getTicketId());

        discordService.updateDiscordSubmissionStatus(discordSubmission.getTicketId(), Status.APPROVED_REVISION_TO_SEND);

        updateMessageAfterProvidingRevision(discordSubmission.getTicketId(), discordSubmission.getRevisionComment());

        DiscordSubmissionDTO discordSubmissionDTO = DiscordSubmissionDTO.builder()
                .ticketId(discordSubmission.getTicketId())
                .artistId(discordSubmission.getArtistId())
                .link(discordSubmission.getLink())
                .status(Status.APPROVED_REVISION_TO_SEND)
                .channelId(discordSubmission.getChannelId())
                .revisionComment(discordSubmission.getRevisionComment())
                .build();

        notifyDiscord(discordSubmissionDTO);
        log.info("Sent the approved provided revision to Discord.");
    }

    private String processAISummary(Long ticketId) {
        TelegramSubmissionPost telegramSubmissionPost = telegramService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No telegram submission post found for ticketId: " + ticketId));

        List<Comment> comments = telegramSubmissionPost.getComments();
        StringBuilder query = new StringBuilder("""
                [SUBMISSION DECLINED]
                List of the comments:

                """);

        for (Comment comment : comments) {
            query.append(comment.getComment()).append("\n\n");
        }

        String aiSummary = aiService.queryAI(String.valueOf(query));

        SendMessage aiResponseSendMessage = SendMessage.builder()
                .text("\uD83E\uDD16 Сгенерированный ответ ИИ для артиста для сабмита с 🆔 " + ticketId + ":\n"
                        + aiSummary)
                .chatId(DISCUSSION_CHAT_ID)
                .build();

        try {
            bot.execute(aiResponseSendMessage);
        } catch (TelegramApiException e) {
            log.error("Error sending the approve decision after AI: {}", e.getMessage());
        }

        return aiSummary;
    }

    public void updateMessageAfterOperation(TelegramSubmissionPost telegramSubmissionPost) {
        List<Vote> votes = telegramSubmissionPost.getVotes();

        String commentUrl = "https://t.me/c/" + String.valueOf(DISCUSSION_CHAT_ID).substring(4) + "/"
                + telegramSubmissionPost.getMirroredMessageId();

        int approveCount = countVotes(votes, "approve");
        int declineCount = countVotes(votes, "decline");
        int approveRevisionCount = countVotes(votes, "approve_revision");

        InlineKeyboardMarkup keyboard = createInlineKeyboard(approveCount, declineCount, approveRevisionCount,
                commentUrl);

        EditMessageText updatedMessage = EditMessageText.builder()
                .chatId(CHANNEL_ID)
                .text(telegramSubmissionPost.getText())
                .messageId(telegramSubmissionPost.getMessageId())
                .replyMarkup(keyboard)
                .build();

        try {
            bot.execute(updatedMessage); // Update the existing message
        } catch (TelegramApiException e) {
            log.error("Error updating the message with the comment url and votes: {}", e.getMessage());
        }
    }

    public void updateMessageAfterDeciding(Long ticketId, String decision) {
        Optional<TelegramSubmissionPost> telegramSubmissionPostOptional = telegramService.findByTicketId(ticketId);

        if (telegramSubmissionPostOptional.isEmpty()) {
            log.error("No telegram submission post found for ticketId: {}", ticketId);
            return;
        }

        TelegramSubmissionPost telegramSubmissionPost = telegramSubmissionPostOptional.get();

        List<Vote> votes = telegramSubmissionPost.getVotes();

        StringBuilder sb = new StringBuilder();

        log.info("Choosing the final decision for Telegram: {}", decision);
        switch (decision) {
            case "approved" -> sb.append("[ ✅ Сабмит принят. ]\n\n");
            case "declined" -> sb.append("[ ❌ Сабмит отклонен. ]\n\n");
            case "approved_revision" ->
                sb.append("[ ✅ Сабмит принят с доработкой. Ожидается текст для доработки! ]\n\n");
            case "closed" -> sb.append("[ ⚠️ Тикет преждевременно закрыт. ]\n\n");
            case "expired" -> sb.append("[ ⌛ Сабмит просрочен. ]\n\n");
        }
        log.info("Final decision for Telegram: {}", sb.toString());

        // Strip any existing status prefix from the message (everything before 🆔).
        // Primarily for EXPIRED submissions.
        String messageText = telegramSubmissionPost.getText();
        int ticketIdIndex = messageText.indexOf("🆔");
        if (ticketIdIndex > 0) {
            messageText = messageText.substring(ticketIdIndex);
        }
        sb.append(messageText);

        String commentUrl = "https://t.me/c/" + String.valueOf(DISCUSSION_CHAT_ID).substring(4) + "/"
                + telegramSubmissionPost.getMirroredMessageId();

        int approveCount = countVotes(votes, "approve");
        int declineCount = countVotes(votes, "decline");
        int approveRevisionCount = countVotes(votes, "approve_revision");

        InlineKeyboardMarkup keyboard = createInlineKeyboard(approveCount, declineCount, approveRevisionCount,
                commentUrl);

        EditMessageText updatedMessage = EditMessageText.builder()
                .chatId(CHANNEL_ID)
                .text(String.valueOf(sb))
                .messageId(telegramSubmissionPost.getMessageId())
                .replyMarkup(keyboard)
                .build();

        try {
            bot.execute(updatedMessage); // Update the existing message
        } catch (TelegramApiException e) {
            log.error("Error updating the message with the decision, comment url and votes: {}", e.getMessage());
        }

        telegramSubmissionPost.setText(String.valueOf(sb));
        try {
            telegramService.save(telegramSubmissionPost);
        } catch (Exception e) {
            log.error("Error saving the updated message to the DB: {}", e.getMessage());
        }
    }

    private void updateMessageAfterProvidingRevision(Long ticketId, String revisionComment) {
        Optional<TelegramSubmissionPost> telegramSubmissionPostOptional = telegramService.findByTicketId(ticketId);

        if (telegramSubmissionPostOptional.isEmpty()) {
            log.error("No telegram submission post found for ticketId: {}", ticketId);
            return;
        }

        TelegramSubmissionPost telegramSubmissionPost = telegramSubmissionPostOptional.get();

        List<Vote> votes = telegramSubmissionPost.getVotes();

        StringBuilder sb = new StringBuilder();
        sb.append("[ ✅ Текст для доработки отправлен артисту. ]\n\n");
        sb.append("🔧 ").append("\"").append(revisionComment).append("\"").append("\n\n");

        // Remove the first line from the original text (everything before the first
        // \n\n)
        String originalText = telegramSubmissionPost.getText();
        int firstDoubleNewlineIndex = originalText.indexOf("\n\n");
        if (firstDoubleNewlineIndex != -1) {
            sb.append(originalText.substring(firstDoubleNewlineIndex + 2));
        } else {
            sb.append(originalText);
        }

        String commentUrl = "https://t.me/c/" + String.valueOf(DISCUSSION_CHAT_ID).substring(4) + "/"
                + telegramSubmissionPost.getMirroredMessageId();

        int approveCount = countVotes(votes, "approve");
        int declineCount = countVotes(votes, "decline");
        int approveRevisionCount = countVotes(votes, "approve_revision");

        InlineKeyboardMarkup keyboard = createInlineKeyboard(approveCount, declineCount, approveRevisionCount,
                commentUrl);

        EditMessageText updatedMessage = EditMessageText.builder()
                .chatId(CHANNEL_ID)
                .text(String.valueOf(sb))
                .messageId(telegramSubmissionPost.getMessageId())
                .replyMarkup(keyboard)
                .build();

        try {
            bot.execute(updatedMessage); // Update the existing message
        } catch (TelegramApiException e) {
            log.error("Error updating the message with the decision, comment url and votes: {}", e.getMessage());
        }
    }

    private InlineKeyboardMarkup createInlineKeyboard(int approveCount, int declineCount, int approveRevisionCount,
            String commentUrl) {
        InlineKeyboardButton approveButton = InlineKeyboardButton.builder()
                .text("\uD83D\uDC4D " + approveCount)
                .callbackData("approve")
                .build();

        InlineKeyboardButton declineButton = InlineKeyboardButton.builder()
                .text("\uD83D\uDC4E " + declineCount)
                .callbackData("decline")
                .build();

        InlineKeyboardButton approveRevisionButton = InlineKeyboardButton.builder()
                .text("🔧 " + approveRevisionCount)
                .callbackData("approve_revision")
                .build();

        if (commentUrl == null) {
            List<InlineKeyboardButton> row = Arrays.asList(approveButton, declineButton, approveRevisionButton);
            List<List<InlineKeyboardButton>> rows = Collections.singletonList(row);

            return InlineKeyboardMarkup.builder()
                    .keyboard(rows)
                    .build();
        } else {
            InlineKeyboardButton commentButton = InlineKeyboardButton.builder()
                    .text("\uD83D\uDC8C")
                    .url(commentUrl)
                    .build();

            List<InlineKeyboardButton> row = Arrays.asList(approveButton, declineButton, approveRevisionButton);
            List<InlineKeyboardButton> row2 = Arrays.asList(commentButton);
            List<List<InlineKeyboardButton>> rows = Arrays.asList(row, row2);

            return InlineKeyboardMarkup.builder()
                    .keyboard(rows)
                    .build();
        }
    }

    protected boolean checkDiscordChannelExists(Long ticketId) {
        Long channelId = discordService.fetchChannelIdFromDatabase(ticketId);

        if (channelId == null) {
            log.error("Channel ID not found for ticketId {}. Treating as non-existent.", ticketId);
            return false;
        }

        String url = "http://discord-bot:8881/api/check-channel-existence?channelId=%d".formatted(channelId);

        try {
            Boolean exists = webClient.build()
                    .get()
                    .uri(url)
                    .retrieve()
                    .bodyToMono(Boolean.class)
                    .block(); // Blocks until response is received
            log.info("Received channel existence response for channelId {}: {}", channelId, exists);

            if (Boolean.FALSE.equals(exists)) {
                log.info("Channel with ID {} does not exist. Terminating vote state.", channelId);
                terminateVoteState(ticketId, "closed");
                return false;
            } else {
                log.info("Channel with ID {} exists.", channelId);
                return true;
            }

        } catch (Exception e) {
            log.error("Error checking channel existence for channelId {}: {}", channelId, e.getMessage());
            return true; // TODO: make fallback, e.g. introduce a circuit breaker mechanism
        }
    }

    public Long extractTicketIdFromPostMessage(String message) {
        // Extracting ticketId from the message
        Pattern pattern = Pattern.compile("🆔 (\\d+)");
        Matcher matcher = pattern.matcher(message);

        if (matcher.find()) {
            String ticketId = matcher.group(1);
            log.info("Found ticketId in the message: {}", ticketId);
            return Long.parseLong(ticketId);
        } else {
            throw new RuntimeException("Invalid message! Can't parse and find the ticket id.");
        }
    }

    protected void terminateVoteState(Long ticketId, String decision) {
        updateMessageAfterDeciding(ticketId, decision);

        if (decision.equals("closed")) {
            log.info("Submission with Ticket ID {} was closed.", ticketId);
            try {
                discordService.updateDiscordSubmissionStatus(ticketId, Status.CLOSED);
            } catch (Exception e) {
                log.error("Error updating the discord submission status TO CLOSED. TicketId {}: {}", ticketId,
                        e.getMessage());
            }
        } else if (decision.equals("to_decide")) {
            log.info("Submission with Ticket ID {} needs to be decided. Handling submission after deadline.", ticketId);
            handleSubmissionAfterDeadline(ticketId);
        } else {
            log.error("Unknown decision: {}", decision);
        }
    }

    private int countVotes(List<Vote> votes, String decision) {
        return (int) votes.stream().filter(v -> v.getDecision().equals(decision)).count();
    }

    public void handleCallbackQuery(CallbackQuery callbackQuery) {
        if (callbackQuery == null) {
            log.error("CallbackQuery is null. Cannot handle vote, handleCallbackQuery method call ignored.");
            return;
        }

        Message message = (Message) callbackQuery.getMessage();
        Integer messageId = message.getMessageId();
        Long ticketId = extractTicketIdFromPostMessage(message.getText());
        Long userId = callbackQuery.getFrom().getId();
        String decision = callbackQuery.getData();

        if (decision.equals("approve") || decision.equals("decline") || decision.equals("approve_revision")) {
            handleVote(ticketId, userId, messageId, decision, callbackQuery);
        } else {
            log.error("Unknown callback query: {}", callbackQuery.getData());
        }
    }

    public void handleVote(Long ticketId, Long userId, Integer messageId, String decision,
            CallbackQuery callbackQuery) {
        DiscordSubmission discordSubmission = discordService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No discord submission found for ticketId: " + ticketId));

        if (discordSubmission.getStatus() == Status.CLOSED
                || discordSubmission.getStatus() == Status.APPROVED
                || discordSubmission.getStatus() == Status.DECLINED
                || discordSubmission.getStatus() == Status.APPROVED_REVISION
                || discordSubmission.getStatus() == Status.APPROVED_REVISION_SENT
                || discordSubmission.getStatus() == Status.APPROVED_REVISION_TO_SEND) {
            log.info("Discord submission status is {}. Skipping vote handling.", discordSubmission.getStatus());

            sendCallbackAnswer(callbackQuery, "⚠️ Решение по сабмиту уже было вынесено.", false);

            return;
        }

        TelegramSubmissionPost telegramSubmissionPost = telegramService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No telegram submission post found for ticketId: " + ticketId));

        List<Vote> votes = telegramSubmissionPost.getVotes();
        List<Comment> comments = telegramSubmissionPost.getComments();

        log.info("messageId in handleVote: {}", messageId);
        log.info("Got ticket with id {} in handleVote", ticketId);

        for (Comment comment : comments) {
            if (comment.getUserId().equals(userId)) {
                Optional<Vote> oldVote = telegramSubmissionPost.getVotes().stream()
                        .filter(v -> v.getUserId().equals(userId))
                        .findFirst();
                if (oldVote.isPresent()) {
                    Vote newVote = oldVote.get();
                    newVote.setDecision(decision);
                } else {
                    Vote vote = Vote.builder()
                            .userId(userId)
                            .decision(decision)
                            .telegramSubmissionPost(telegramSubmissionPost)
                            .build();
                    votes.add(vote);
                }

                telegramSubmissionPost.setVotes(votes);

                try {
                    telegramService.save(telegramSubmissionPost);
                    log.info("Saved the user's {} vote {} to the database.", userId, decision);
                } catch (Exception e) {
                    log.error("Error saving the vote: {}", e.getMessage());
                }

                int approveCount = countVotes(votes, "approve");
                int declineCount = countVotes(votes, "decline");
                int approveRevisionCount = countVotes(votes, "approve_revision");
                int totalVoteCount = approveCount + declineCount + approveRevisionCount;

                updateMessageAfterOperation(telegramSubmissionPost);

                if (totalVoteCount == requiredVoteCountToDecide) {
                    decideSubmission(ticketId, approveCount, declineCount, approveRevisionCount);
                }

                log.info("User with ID {} voted '{}' for ticket {}. Approve: {}, Decline: {}, Approve Revision: {}",
                        userId, ticketId, decision, approveCount, declineCount, approveRevisionCount);

                return;
            }
        }

        sendCallbackAnswer(callbackQuery, "⚠️ Сперва нужен комментарий в \uD83D\uDC8C!", true);
    }

    // handle vote command
    public void handleVoteCommand(Long ticketId, Long userId, Integer messageId, String decision) {
        DiscordSubmission discordSubmission = discordService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No discord submission found for ticketId: " + ticketId));

        if (discordSubmission.getStatus() == Status.CLOSED
                || discordSubmission.getStatus() == Status.APPROVED
                || discordSubmission.getStatus() == Status.DECLINED
                || discordSubmission.getStatus() == Status.APPROVED_REVISION
                || discordSubmission.getStatus() == Status.APPROVED_REVISION_SENT
                || discordSubmission.getStatus() == Status.APPROVED_REVISION_TO_SEND) {
            log.info("Discord submission status is closed already. Skipping vote handling.");

            SendMessage message = SendMessage.builder()
                    .chatId(DISCUSSION_CHAT_ID)
                    .text("⚠️ Решение по сабмиту уже было вынесено.")
                    .replyToMessageId(messageId)
                    .build();
            try {
                bot.execute(message);
            } catch (TelegramApiException e) {
                log.error("Error sending the message: {}", e.getMessage());
            }

            return;
        }

        TelegramSubmissionPost telegramSubmissionPost = telegramService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No telegram submission post found for ticketId: " + ticketId));

        List<Vote> votes = telegramSubmissionPost.getVotes();
        List<Comment> comments = telegramSubmissionPost.getComments();

        log.info("Got ticket with id {} in handleVoteCommand", ticketId);

        for (Comment comment : comments) {
            if (comment.getUserId().equals(userId)) {
                Optional<Vote> oldVote = telegramSubmissionPost.getVotes().stream()
                        .filter(v -> v.getUserId().equals(userId))
                        .findFirst();
                if (oldVote.isPresent()) {
                    Vote newVote = oldVote.get();
                    newVote.setDecision(decision);
                } else {
                    Vote vote = Vote.builder()
                            .userId(userId)
                            .decision(decision)
                            .telegramSubmissionPost(telegramSubmissionPost)
                            .build();
                    votes.add(vote);
                }

                telegramSubmissionPost.setVotes(votes);

                try {
                    telegramService.save(telegramSubmissionPost);
                    log.info("Saved the user's {} vote {} to the database.", userId, decision);
                } catch (Exception e) {
                    log.error("Error saving the vote: {}", e.getMessage());
                }

                int approveCount = countVotes(votes, "approve");
                int declineCount = countVotes(votes, "decline");
                int approveRevisionCount = countVotes(votes, "approve_revision");
                int totalVoteCount = approveCount + declineCount + approveRevisionCount;

                updateMessageAfterOperation(telegramSubmissionPost);

                if (totalVoteCount == requiredVoteCountToDecide) {
                    decideSubmission(ticketId, approveCount, declineCount, approveRevisionCount);
                }

                log.info("User with ID {} voted '{}' for ticket {}. Approve: {}, Decline: {}, Approve Revision: {}",
                        userId, ticketId, decision, approveCount, declineCount, approveRevisionCount);

                return;
            }
        }
    }

    public void handleComment(Long ticketId, Long userId, String comment) {
        DiscordSubmission discordSubmission = discordService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No discord submission found for ticketId: " + ticketId));
        if (discordSubmission.getStatus() == Status.CLOSED
                || discordSubmission.getStatus() == Status.APPROVED
                || discordSubmission.getStatus() == Status.DECLINED
                || discordSubmission.getStatus() == Status.APPROVED_REVISION
                || discordSubmission.getStatus() == Status.APPROVED_REVISION_SENT
                || discordSubmission.getStatus() == Status.APPROVED_REVISION_TO_SEND) {
            log.info("Discord submission status is not pending. Skipping comment handling.");

            return;
        }

        TelegramSubmissionPost telegramSubmissionPost = telegramService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No telegram submission post found for ticketId: " + ticketId));

        log.info("User with ID {} commented on ticket {}. Their comment: {}", userId, ticketId, comment);

        Optional<Comment> oldComment = telegramSubmissionPost.getComments().stream()
                .filter(c -> c.getUserId().equals(userId))
                .findFirst();

        if (oldComment.isPresent()) {
            Comment newComment = oldComment.get();
            newComment.setComment(comment);
        } else {
            Comment newComment = Comment.builder()
                    .userId(userId)
                    .comment(comment)
                    .telegramSubmissionPost(telegramSubmissionPost)
                    .build();
            telegramSubmissionPost.getComments().add(newComment);
        }

        try {
            telegramService.save(telegramSubmissionPost);
        } catch (Exception e) {
            log.error("Error saving the comment: {}", e.getMessage());
        }

        log.info("Saved the comment to the database.");
    }

    public void handleProvideRevisionForSubmission(Long ticketId, Long userId, String comment) {
        DiscordSubmission discordSubmission = discordService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No discord submission found for ticketId: " + ticketId));

        if (discordSubmission.getStatus() != Status.APPROVED_REVISION) {
            log.info(
                    "Discord submission status is not approved with revision. Skipping provide revision for submission.");
            return;
        }

        log.info("User with ID {} provided revision for ticket {}. Their revision: {}", userId, ticketId, comment);

        discordService.updateRevisionComment(ticketId, comment);
        log.info("Updated the revision comment to the database for submission with ticketId: {}", ticketId);

        // Set the comment on the object so provideRevisionForSubmission has the correct
        // value
        discordSubmission.setRevisionComment(comment);

        provideRevisionForSubmission(discordSubmission);
    }

    public void notifyDiscord(DiscordSubmissionDTO discordSubmissionDTO) {
        producer.sendSubmissionDecisionToDiscord(
                "responses-exchange",
                "responses-key",
                discordSubmissionDTO);
    }

    private void sendCallbackAnswer(CallbackQuery callbackQuery, String text, Boolean showAlert) {
        AnswerCallbackQuery answer = AnswerCallbackQuery.builder()
                .callbackQueryId(callbackQuery.getId())
                .text(text)
                .showAlert(showAlert)
                .build();

        try {
            bot.execute(answer);
        } catch (TelegramApiException e) {
            log.error("Error sending callback answer: {}", e.getMessage());
        }
    }

    public void handleInstantDecline(Long ticketId, Long userId, String comment) {
        log.info("Inside the handleInstantDecline method.");

        // check if submission is not pending
        DiscordSubmission discordSubmission = discordService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No discord submission found for ticketId: " + ticketId));

        if (discordSubmission.getStatus() == Status.CLOSED
                || discordSubmission.getStatus() == Status.APPROVED
                || discordSubmission.getStatus() == Status.DECLINED
                || discordSubmission.getStatus() == Status.APPROVED_REVISION
                || discordSubmission.getStatus() == Status.APPROVED_REVISION_SENT
                || discordSubmission.getStatus() == Status.APPROVED_REVISION_TO_SEND) {
            log.info("Discord submission status is not pending or expired. Skipping instant decline.");
            return;
        }

        handleComment(ticketId, userId, comment);

        // Create a decline vote
        TelegramSubmissionPost telegramSubmissionPost = telegramService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No telegram submission post found for ticketId: " + ticketId));

        List<Vote> votes = telegramSubmissionPost.getVotes();

        Optional<Vote> oldVote = telegramSubmissionPost.getVotes().stream()
                .filter(v -> v.getUserId().equals(userId))
                .findFirst();

        log.info("Old vote: {}", oldVote);

        if (oldVote.isPresent()) {
            log.info("User with ID {} already voted. Deleting the vote.", userId);
            votes.remove(oldVote.get());
            telegramSubmissionPost.setVotes(votes);
            try {
                telegramService.save(telegramSubmissionPost);
            } catch (Exception e) {
                log.error("Error saving the instant decline vote after deleting the old vote: {}", e.getMessage());
            }
        }

        log.info("Votes after deleting the old vote: {}", votes);

        Vote vote = Vote.builder()
                .userId(userId)
                .decision("decline")
                .telegramSubmissionPost(telegramSubmissionPost)
                .build();
        votes.add(vote);

        telegramSubmissionPost.setVotes(votes);

        log.info("Votes after adding the instant decline vote: {}", votes);

        try {
            telegramService.save(telegramSubmissionPost);
            log.info("Saved the instant decline vote to the database.");
        } catch (Exception e) {
            log.error("Error saving the instant decline vote: {}", e.getMessage());
        }

        // Process the decline
        declineSubmission(ticketId, Status.INSTA_DECLINED);

        log.info("Instant decline processed for ticketId: {}", ticketId);
    }

    private void sendSubmissionExpired(Long ticketId) {
        TelegramSubmissionPost telegramSubmissionPost = telegramService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No telegram submission post found for ticketId: " + ticketId));

        StringBuilder sb = new StringBuilder("⌛ Сабмит с 🆔 " + ticketId + " был просрочен.");
        sb.append("\n\n🔗 " + generateSubmissionLink(telegramSubmissionPost));

        log.info("Compiled result for expired submission: {}", sb);

        SendMessage message = new SendMessage();
        message.setChatId(GROUP_ID);
        message.setText(String.valueOf(sb));
        message.enableHtml(true);

        try {
            bot.execute(message);
        } catch (TelegramApiException e) {
            log.error("Error sending the alert about expired submission: {}. Full stack trace: {}", e.getMessage(),
                    e.getStackTrace());
        }
    }

    @Scheduled(fixedRate = 300000) // Every 5 minutes
    public void checkSubmissions() {
        log.info("Checking the submissions...");
        Optional<List<DiscordSubmission>> pendingSubmissions = discordService.findByStatus(Status.PENDING);

        if (pendingSubmissions.isPresent()) {
            log.info("Found {} pending submissions in checkForReminders.", pendingSubmissions.get().size());

            for (DiscordSubmission submission : pendingSubmissions.get()) {
                Long ticketId = submission.getTicketId();

                if (!checkDiscordChannelExists(ticketId)) {
                    continue;
                }

                if (LocalDateTime.now().isAfter(submission.getDeadline())) {
                    log.info("Vote deadline for ticketId: {} has passed. Terminating vote state.", ticketId);
                    terminateVoteState(ticketId, "to_decide");
                    continue;
                }

                Duration votingDuration = Duration.between(
                        submission.getTimestamp(),
                        LocalDateTime.now());

                Duration totalDuration = Duration.between(
                        submission.getTimestamp(),
                        submission.getDeadline());

                // Send reminder at 40% and 80% of voting time
                double votingTimePercentage = (double) votingDuration.toMinutes() / totalDuration.toMinutes() * 100;
                double roundedPercentage = Math.round(votingTimePercentage);

                // Only send reminders at exactly 40% and 80%
                if (roundedPercentage == 40 || roundedPercentage == 80) {
                    TelegramSubmissionPost post = telegramService.findByTicketId(ticketId)
                            .orElseThrow(() -> new RuntimeException(
                                    "No telegram submission post found for ticketId: " + ticketId));

                    boolean reminderAlreadySent = (roundedPercentage == 40 && post.getReminderSentAt40Percent()) ||
                            (roundedPercentage == 80 && post.getReminderSentAt80Percent());

                    if (!reminderAlreadySent) {
                        sendReminder(ticketId, post.getMessageId());
                        log.info("Sent reminder for ticketId: {} at {}% of voting time", ticketId, roundedPercentage);

                        // Update the reminder flags in the database
                        if (roundedPercentage == 40) {
                            post.setReminderSentAt40Percent(true);
                        } else if (roundedPercentage == 80) {
                            post.setReminderSentAt80Percent(true);
                        }
                        try {
                            telegramService.save(post);
                        } catch (Exception e) {
                            log.error("Error saving the reminder flags: {}", e.getMessage());
                        }
                    }
                }
            }
        }
    }

    public void handleSubmissionInfo(Long ticketId, Long senderId) {
        log.info("Inside the handleSubmissionInfo method.");

        DiscordSubmission discordSubmission = discordService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No discord submission found for ticketId: " + ticketId));

        TelegramSubmissionPost telegramSubmissionPost = telegramService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No telegram submission post found for ticketId: " + ticketId));

        String postLink = generateSubmissionLink(telegramSubmissionPost);

        String status = "";
        switch (discordSubmission.getStatus()) {
            case PENDING:
                status = "[ Ожидает решения ⏳ ]";
                break;
            case APPROVED:
                status = "[ Принят ✅ ]";
                break;
            case APPROVED_REVISION:
                status = "[ Принят с доработкой 🔧. Ожидает сообщения...]";
                break;
            case APPROVED_REVISION_SENT:
                status = "[ Доработка отправлена артисту 📝 ]";
                break;
            case DECLINED:
                status = "[ Отклонен ❌ ]";
                break;
            case INSTA_DECLINED:
                status = "[ Моментально отклонен ❌ ]";
                break;
            case EXPIRED:
                status = "[ Просрочен ⏳ ]";
                break;
            default:
                break;
        }

        StringBuilder result = new StringBuilder();
        result.append("🆔 ").append(ticketId).append("\n");
        result.append("📍 ").append(status).append("\n");
        // sb.append("👤 Автор: ").append(discordSubmission.getAuthor()).append("\n");
        // result.append("🕒 Дата:
        // ").append(discordSubmission.getTimestamp().format(formatter)).append("\n");
        // result.append("🕒 Дедлайн:
        // ").append(discordSubmission.getDeadline().format(formatter)).append("\n");

        Duration timeUntilDeadline = Duration.between(LocalDateTime.now(), discordSubmission.getDeadline());
        long days = timeUntilDeadline.toDays();
        long hours = timeUntilDeadline.toHoursPart();
        long minutes = timeUntilDeadline.toMinutesPart();

        // todo: add decision_timestamp to DB and models
        if (discordSubmission.getStatus() == Status.PENDING) {
            result.append("⏳ <b>")
                    .append(days).append(" д. ")
                    .append(hours).append(" ч. ")
                    .append(minutes).append(" мин.</b>\n");
        } else if (discordSubmission.getStatus() == Status.EXPIRED) {
            result.append("📅 Дата просрочки: <b>")
                    .append(discordSubmission.getDeadline().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")))
                    .append("</b>. Прошло: <b>");
            Duration timeSinceDeadline = Duration.between(discordSubmission.getDeadline(), LocalDateTime.now());
            long daysSinceDeadline = Math.abs(timeSinceDeadline.toDays());
            long hoursSinceDeadline = Math.abs(timeSinceDeadline.toHoursPart());
            result.append(daysSinceDeadline).append(" д. ").append(hoursSinceDeadline).append(" ч.</b> \n\n");
        } else {
            result.append("📅 Дата отправки: <b>")
                    .append(discordSubmission.getTimestamp().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")))
                    .append("</b>\n\n");
        }

        result.append("🔗 ").append(postLink).append("\n\n");

        // comments
        for (Comment comment : telegramSubmissionPost.getComments()) {
            Long staffMemberId = comment.getUserId();
            String staffMemberName = staffMembers.get(staffMemberId);

            Optional<Vote> vote = telegramSubmissionPost.getVotes().stream()
                    .filter(v -> v.getUserId().equals(staffMemberId))
                    .findFirst();

            if (vote.isPresent()) {
                switch (vote.get().getDecision()) {
                    case "approve":
                        result.append("👍 <b>").append(staffMemberName).append("</b>: ").append(comment.getComment())
                                .append("\n\n");
                        break;
                    case "decline":
                        result.append("👎 <b>").append(staffMemberName).append("</b>: ").append(comment.getComment())
                                .append("\n\n");
                        break;
                    case "approve_revision":
                        result.append("🔧 <b>").append(staffMemberName).append("</b>: ").append(comment.getComment())
                                .append("\n\n");
                        break;
                }
            } else {
                result.append("💬 <b>").append(staffMemberName).append("</b>: ").append(comment.getComment())
                        .append("\n\n");
            }
        }

        if (discordSubmission.getStatus() == Status.APPROVED_REVISION_SENT) {
            result.append("📝 ")
                    .append("Сообщение о доработке: \n")
                    .append(discordSubmission.getRevisionComment())
                    .append("\n\n");
        }

        log.info("Compiled result for submission info: {}", result);

        SendMessage message = new SendMessage();
        message.setChatId(DISCUSSION_CHAT_ID);
        message.setText(result.toString());
        message.enableHtml(true);
        try {
            bot.execute(message);
        } catch (TelegramApiException e) {
            log.error("Error sending the submission info: {}", e.getMessage());
        }
    }

    public void handlePendingSubmissions(Long senderId) {

        if (!staffMembers.containsKey(senderId)) {
            log.warn("Non-staff member {} tried to use /pending command", senderId);
            return;
        }

        List<DiscordSubmission> pendingSubmissions = discordService.findByStatus(Status.PENDING)
                .orElseThrow(() -> new RuntimeException("No pending submissions found"));
        pendingSubmissions.sort(Comparator.comparing(DiscordSubmission::getTicketId));

        List<DiscordSubmission> expiredSubmissions = checkForExpiredSubmissionsInDiscord();
        expiredSubmissions.sort(Comparator.comparing(DiscordSubmission::getTicketId));

        List<DiscordSubmission> approvedRevisionSubmissions = discordService.findByStatus(Status.APPROVED_REVISION)
                .orElseThrow(() -> new RuntimeException("No approved revision submissions found"));
        approvedRevisionSubmissions.sort(Comparator.comparing(DiscordSubmission::getTicketId));

        log.info("Expired submissions: {}", expiredSubmissions);
        log.info("Approved revision submissions: {}", approvedRevisionSubmissions);

        StringBuilder sb = new StringBuilder();
        sb.append("🔍 Список всех ожидающих сабмитов для <b>").append(staffMembers.get(senderId)).append("</b>:\n\n");

        int pendingSubmissionsCount = 0;
        for (DiscordSubmission discordSubmission : pendingSubmissions) {
            TelegramSubmissionPost telegramSubmissionPost = telegramService
                    .findByTicketId(discordSubmission.getTicketId())
                    .orElseThrow(() -> new RuntimeException("No telegram submission post found for ticketId: "
                            + discordSubmission.getTicketId()));
            // if the staff member has NOT commented or voted on the submission..
            if (!telegramSubmissionPost.getComments().stream()
                    .anyMatch(comment -> comment.getUserId().equals(senderId))
                    && !telegramSubmissionPost.getVotes().stream()
                            .anyMatch(vote -> vote.getUserId().equals(senderId))) {
                pendingSubmissionsCount++;
                generatePendingSubmissionsMessage(sb, discordSubmission, telegramSubmissionPost);
                sb.append("Требуется <b>комментарий</b> и <b>голос</b>.\n\n");
            } else if (telegramSubmissionPost.getComments().stream()
                    .anyMatch(comment -> comment.getUserId().equals(senderId))
                    && !telegramSubmissionPost.getVotes().stream()
                            .anyMatch(vote -> vote.getUserId().equals(senderId))) {
                pendingSubmissionsCount++;
                generatePendingSubmissionsMessage(sb, discordSubmission, telegramSubmissionPost);
                sb.append("Требуется <b>голос</b>.\n\n");
            }
        }

        if (pendingSubmissionsCount == 0)

        {
            sb.delete(sb.length() - 2, sb.length());
            sb.append("\n\n✅ Ожидающих сабмитов нет.\n\n");
        }

        boolean listOfExpiredSubmissionsSent = false;
        int expiredSubmissionsCount = 0;
        if (expiredSubmissions.size() > 0) {
            sb.append("\n");
            for (DiscordSubmission expiredDiscordSubmission : expiredSubmissions) {
                TelegramSubmissionPost telegramSubmissionPost = telegramService
                        .findByTicketId(expiredDiscordSubmission.getTicketId())
                        .orElseThrow(() -> new RuntimeException("No telegram submission post found for ticketId: "
                                + expiredDiscordSubmission.getTicketId()));

                if (!telegramSubmissionPost.getComments().stream()
                        .anyMatch(comment -> comment.getUserId().equals(senderId))
                        || !telegramSubmissionPost.getVotes().stream()
                                .anyMatch(vote -> vote.getUserId().equals(senderId))) {
                    if (!listOfExpiredSubmissionsSent) {
                        sb.append("⌛ Список всех просроченных сабмитов для юзера:\n\n");
                        listOfExpiredSubmissionsSent = true;
                    }
                    generateExpiredSubmissionsMessage(sb, expiredDiscordSubmission, telegramSubmissionPost);
                    expiredSubmissionsCount++;
                }
            }
        }

        boolean listOfApprovedRevisionSubmissionsSent = false;
        int approvedRevisionSubmissionsCount = 0;
        if (approvedRevisionSubmissions.size() > 0) {
            sb.append("\n");
            for (DiscordSubmission approvedRevisionDiscordSubmission : approvedRevisionSubmissions) {
                TelegramSubmissionPost telegramSubmissionPost = telegramService
                        .findByTicketId(approvedRevisionDiscordSubmission.getTicketId())
                        .orElseThrow(() -> new RuntimeException("No telegram submission post found for ticketId: "
                                + approvedRevisionDiscordSubmission.getTicketId()));
                if (!telegramSubmissionPost.getComments().stream()
                        .anyMatch(comment -> comment.getUserId().equals(senderId))
                        || !telegramSubmissionPost.getVotes().stream()
                                .anyMatch(vote -> vote.getUserId().equals(senderId))) {
                    if (!listOfApprovedRevisionSubmissionsSent) {
                        sb.append("🔧 Список всех сабмитов, которые требуют доработки для юзера:\n\n");
                        listOfApprovedRevisionSubmissionsSent = true;
                    }
                    generateApprovedRevisionSubmissionsMessage(sb, approvedRevisionDiscordSubmission,
                            telegramSubmissionPost);
                    approvedRevisionSubmissionsCount++;
                }
            }
        }

        if (pendingSubmissionsCount == 0 && expiredSubmissionsCount == 0 && approvedRevisionSubmissionsCount == 0) {
            SendMessage message = new SendMessage();
            message.setChatId(DISCUSSION_CHAT_ID);
            message.setText(
                    "Поздравляем! У вас нет ожидающих сабмитов, просроченных сабмитов или сабмитов, которые требуют доработки. Вы прекрасны! ✨\n\nС уважением,\n<b>Music Label Subs</b>");
            message.enableHtml(true);
            try {
                bot.execute(message);
            } catch (TelegramApiException e) {
                log.error("Error sending the pending submissions message: {}", e.getMessage());
            }
            return;
        }

        SendMessage message = new SendMessage();
        message.setChatId(DISCUSSION_CHAT_ID);
        message.setText(sb.toString());
        message.enableHtml(true);
        try {
            bot.execute(message);
        } catch (TelegramApiException e) {
            log.error("Error sending the pending submissions message: {}", e.getMessage());
        }
    }

    private String generatePendingSubmissionsMessage(StringBuilder sb, DiscordSubmission discordSubmission,
            TelegramSubmissionPost telegramSubmissionPost) {
        sb.append("🆔 ").append(discordSubmission.getTicketId()).append("\n");
        sb.append("🔗 ").append(generateSubmissionLink(telegramSubmissionPost)).append("\n");

        Duration timeUntilDeadline = Duration.between(LocalDateTime.now(), discordSubmission.getDeadline());
        long days = timeUntilDeadline.toDays();
        long hours = timeUntilDeadline.toHoursPart();
        long minutes = timeUntilDeadline.toMinutesPart();

        sb.append("⏳ ")
                .append(days).append(" д. ")
                .append(hours).append(" ч. ")
                .append(minutes).append(" мин.\n");

        return sb.toString();
    }

    private String generateSubmissionLink(TelegramSubmissionPost telegramSubmissionPost) {
        return new StringBuilder("https://t.me/c/")
                .append(String.valueOf(CHANNEL_ID).substring(4))
                .append("/")
                .append(telegramSubmissionPost.getMessageId())
                .toString();
    }

    private String generateExpiredSubmissionsMessage(StringBuilder sb, DiscordSubmission discordSubmission,
            TelegramSubmissionPost telegramSubmissionPost) {
        sb.append("🆔 ").append(discordSubmission.getTicketId()).append("\n");
        sb.append("🔗 ").append(generateSubmissionLink(telegramSubmissionPost)).append("\n");
        sb.append("📅 Дата просрочки: <b>")
                .append(discordSubmission.getDeadline().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")))
                .append("</b>. Прошло: <b>");
        Duration timeSinceDeadline = Duration.between(discordSubmission.getDeadline(), LocalDateTime.now());
        long daysSinceDeadline = Math.abs(timeSinceDeadline.toDays());
        long hoursSinceDeadline = Math.abs(timeSinceDeadline.toHoursPart());
        sb.append(daysSinceDeadline).append(" д. ").append(hoursSinceDeadline).append(" ч.</b> \n\n");

        return sb.toString();
    }

    private String generateApprovedRevisionSubmissionsMessage(StringBuilder sb, DiscordSubmission discordSubmission,
            TelegramSubmissionPost telegramSubmissionPost) {
        sb.append("🆔 ").append(discordSubmission.getTicketId()).append("\n");
        sb.append("🔗 ").append(generateSubmissionLink(telegramSubmissionPost)).append("\n");
        sb.append("📅 Дата отправки: <b>")
                .append(discordSubmission.getTimestamp().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")))
                .append("</b>\n\n");

        return sb.toString();
    }

    private void handleSubmissionAfterDeadline(Long ticketId) {
        DiscordSubmission discordSubmission = discordService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No discord submission found for ticketId: " + ticketId));

        TelegramSubmissionPost telegramSubmissionPost = telegramService.findByTicketId(ticketId)
                .orElseThrow(() -> new RuntimeException("No telegram submission post found for ticketId: " + ticketId));

        List<Vote> votes = telegramSubmissionPost.getVotes();

        // lets handle the votes first and decide if the submission is approved or
        // declined before we mark it as expired
        int approveCount = countVotes(votes, "approve");
        int declineCount = countVotes(votes, "decline");
        int approveRevisionCount = countVotes(votes, "approve_revision");

        if (approveCount == 2) {
            approveSubmission(ticketId);
            log.info("Submission with ticketId: {} was approved by 2 staff members.", ticketId);
            return;
        } else if (declineCount == 2) {
            declineSubmission(ticketId, Status.DECLINED);
            log.info("Submission with ticketId: {} was declined by 2 staff members.", ticketId);
            return;
        } else if (approveRevisionCount + approveCount > declineCount && approveRevisionCount + approveCount >= 2) {
            approveRevisionSubmission(ticketId);
            log.info(
                    "Submission with ticketId: {} was approved for revision by {} staff members. Declined by {} staff members. Approved revision by {} staff members.",
                    ticketId,
                    approveRevisionCount + approveCount,
                    declineCount,
                    approveRevisionCount);
            return;
        }

        // if we got here, it means that the submission is expired and we need to notify
        // the discord channel
        // and mark the submission as expired in the database
        discordService.updateDiscordSubmissionStatus(ticketId, Status.EXPIRED);

        updateMessageAfterDeciding(ticketId, "expired");

        DiscordSubmissionDTO discordSubmissionDTO = DiscordSubmissionDTO.builder()
                .ticketId(ticketId)
                .artistId(discordSubmission.getArtistId())
                .status(Status.EXPIRED)
                .channelId(discordSubmission.getChannelId())
                .build();

        log.info("Discord submission DTO prepared for notification about expired submission: {}", discordSubmissionDTO);

        sendSubmissionExpired(ticketId);
        notifyDiscord(discordSubmissionDTO);
    }

    private List<DiscordSubmission> checkForExpiredSubmissionsInDiscord() {
        List<DiscordSubmission> expiredSubmissions = webClient.build()
                .get()
                .uri("http://discord-bot:8881/api/get-expired-submissions")
                .retrieve()
                .bodyToFlux(DiscordSubmission.class)
                .collectList()
                .block();

        return expiredSubmissions;
    }
}
