package com.musiclabel.telegrambot.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.web.reactive.function.client.WebClient;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import com.musiclabel.telegrambot.ai.service.AIService;
import com.musiclabel.telegrambot.bot.TelegramBot;
import com.musiclabel.telegrambot.discord.entity.DiscordSubmission;
import com.musiclabel.telegrambot.discord.entity.Status;
import com.musiclabel.telegrambot.discord.service.DiscordService;
import com.musiclabel.telegrambot.telegram.entity.Comment;
import com.musiclabel.telegrambot.telegram.entity.TelegramSubmissionPost;
import com.musiclabel.telegrambot.telegram.entity.Vote;
import com.musiclabel.telegrambot.telegram.service.TelegramService;

import reactor.core.publisher.Flux;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SubmissionsServiceTest {

    @Mock
    private TelegramBot bot;
    @Mock
    private DiscordService discordService;
    @Mock
    private TelegramService telegramService;
    @Mock
    private AIService aiService;
    @Mock
    private RabbitMQProducer producer;
    @Mock
    private WebClient.Builder webClientBuilder;
    @Mock
    private WebClient webClient;
    @Mock
    private WebClient.RequestHeadersUriSpec requestHeadersUriSpec;
    @Mock
    private WebClient.RequestHeadersSpec requestHeadersSpec;
    @Mock
    private WebClient.ResponseSpec responseSpec;

    private SubmissionsService submissionsService;

    // Test config constants must match app properties used in service constructor
    private static final String CHANNEL_ID = "-1";
    private static final String GROUP_ID = "-1";
    private static final String DISCUSSION_CHAT_ID = "-1";
    private static final int REQUIRED_VOTES = 3;

    // Staff IDs that will be configured into the service's staffMembers map via
    // constructor
    private static final Long STAFF1_ID = 1L;
    private static final Long STAFF2_ID = 2L;
    private static final Long STAFF3_ID = 3L;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        setupWebClientMock(Flux.empty());

        submissionsService = new SubmissionsService(
                CHANNEL_ID,
                GROUP_ID,
                DISCUSSION_CHAT_ID,
                REQUIRED_VOTES,
                STAFF1_ID,
                STAFF2_ID,
                STAFF3_ID,
                bot,
                discordService,
                telegramService,
                aiService,
                producer,
                webClientBuilder);
    }

    private void setupWebClientMock(Flux<DiscordSubmission> expiredSubmissions) {
        // Setup WebClient mock chain
        when(webClientBuilder.build()).thenReturn(webClient);
        when(webClient.get()).thenReturn(requestHeadersUriSpec);
        when(requestHeadersUriSpec.uri(anyString())).thenReturn(requestHeadersSpec);
        when(requestHeadersSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.bodyToFlux(DiscordSubmission.class)).thenReturn(expiredSubmissions);
    }

    private DiscordSubmission createDiscordSubmission(long ticketId, Status status) {
        // Use future deadline for PENDING, past deadline for EXPIRED
        LocalDateTime deadline = (status == Status.EXPIRED)
                ? LocalDateTime.now().minusDays(3)
                : LocalDateTime.now().plusDays(4);

        return DiscordSubmission.builder()
                .ticketId(ticketId)
                .artistId(42L)
                .status(status)
                .channelId(555L)
                .timestamp(LocalDateTime.now().minusDays(3))
                .deadline(deadline)
                .build();
    }

    private TelegramSubmissionPost createTelegramPost(long ticketId, List<Comment> comments, List<Vote> votes) {
        return TelegramSubmissionPost.builder()
                .ticketId(ticketId)
                .messageId(777)
                .text("dummy")
                .comments(comments)
                .votes(votes)
                .reminderSentAt40Percent(false)
                .reminderSentAt80Percent(false)
                .build();
    }

    @Test
    void handlePendingSubmissions_nonStaff_doesNothing() {
        // Non-staff senderId
        Long nonStaff = 999L;

        submissionsService.handlePendingSubmissions(nonStaff);

        // Ensure nothing attempted against dependencies
        verifyNoInteractions(discordService, telegramService, bot);
    }

    @Test
    void handlePendingSubmissions_pendingNeedsCommentAndVote_sendsList() throws Exception {
        Long staffId = STAFF1_ID; // in staff map

        DiscordSubmission pending = createDiscordSubmission(101L, Status.PENDING);
        List<DiscordSubmission> pendings = List.of(pending);
        when(discordService.findByStatus(Status.PENDING)).thenReturn(Optional.of(pendings));
        when(discordService.findByStatus(Status.EXPIRED)).thenReturn(Optional.of(new ArrayList<>()));
        when(discordService.findByStatus(Status.APPROVED_REVISION)).thenReturn(Optional.of(new ArrayList<>()));

        // No comment and no vote by staff -> should appear in message as needing both
        List<Comment> comments = new ArrayList<>();
        List<Vote> votes = new ArrayList<>();
        TelegramSubmissionPost post = createTelegramPost(101L, comments, votes);
        when(telegramService.findByTicketId(101L)).thenReturn(Optional.of(post));

        ArgumentCaptor<SendMessage> sendCaptor = ArgumentCaptor.forClass(SendMessage.class);

        submissionsService.handlePendingSubmissions(staffId);

        verify(bot, times(1)).execute(sendCaptor.capture());
        SendMessage sent = sendCaptor.getValue();
        assertThat(sent.getChatId()).isEqualTo(DISCUSSION_CHAT_ID);
        assertThat(sent.getText())
                .contains("Список всех ожидающих сабмитов")
                .contains("🆔 101")
                .contains("Требуется <b>комментарий</b> и <b>голос</b>.");

        System.out.println("\n=== Telegram message (pending: needs comment and vote) ===\n" + sent.getText() + "\n");
    }

    @Test
    void handlePendingSubmissions_pendingHasCommentButNoVote_sendsNeedsVote() throws Exception {
        Long staffId = STAFF2_ID;

        DiscordSubmission pending = createDiscordSubmission(202L, Status.PENDING);
        when(discordService.findByStatus(Status.PENDING)).thenReturn(Optional.of(List.of(pending)));
        when(discordService.findByStatus(Status.EXPIRED)).thenReturn(Optional.of(new ArrayList<>()));
        when(discordService.findByStatus(Status.APPROVED_REVISION)).thenReturn(Optional.of(new ArrayList<>()));

        Comment comment = Comment.builder().userId(staffId).comment("ok").build();
        TelegramSubmissionPost post = createTelegramPost(202L, new ArrayList<>(List.of(comment)), new ArrayList<>());
        when(telegramService.findByTicketId(202L)).thenReturn(Optional.of(post));

        ArgumentCaptor<SendMessage> sendCaptor = ArgumentCaptor.forClass(SendMessage.class);

        submissionsService.handlePendingSubmissions(staffId);

        verify(bot).execute(sendCaptor.capture());
        String text = sendCaptor.getValue().getText();
        assertThat(text)
                .contains("🆔 202")
                .contains("Требуется <b>голос</b>.");

        System.out.println("\n=== Telegram message (pending: has comment, needs vote) ===\n" + text + "\n");
    }

    @Test
    void handlePendingSubmissions_expiredShownWhenMissingEitherCommentOrVote() throws Exception {
        Long staffId = STAFF3_ID;

        when(discordService.findByStatus(Status.PENDING)).thenReturn(Optional.of(new ArrayList<>()));
        when(discordService.findByStatus(Status.APPROVED_REVISION)).thenReturn(Optional.of(new ArrayList<>()));

        DiscordSubmission expired1 = createDiscordSubmission(303L, Status.EXPIRED);
        DiscordSubmission expired2 = createDiscordSubmission(404L, Status.EXPIRED);

        // Setup WebClient mock to return expired submissions
        setupWebClientMock(Flux.fromIterable(List.of(expired1, expired2)));

        // expired1: has comment by staff, but no vote -> should be listed
        Comment staffComment = Comment.builder().userId(staffId).comment("comment").build();
        TelegramSubmissionPost post1 = createTelegramPost(303L, new ArrayList<>(List.of(staffComment)),
                new ArrayList<>());

        // expired2: has vote by staff, but no comment -> should be listed
        Vote staffVote = Vote.builder().userId(staffId).decision("approve").build();
        TelegramSubmissionPost post2 = createTelegramPost(404L, new ArrayList<>(), new ArrayList<>(List.of(staffVote)));

        when(telegramService.findByTicketId(303L)).thenReturn(Optional.of(post1));
        when(telegramService.findByTicketId(404L)).thenReturn(Optional.of(post2));

        ArgumentCaptor<SendMessage> sendCaptor = ArgumentCaptor.forClass(SendMessage.class);

        submissionsService.handlePendingSubmissions(staffId);

        verify(bot).execute(sendCaptor.capture());
        String text = sendCaptor.getValue().getText();
        assertThat(text).contains("⌛ Список всех просроченных сабмитов для юзера:");
        assertThat(text).contains("🆔 303");
        assertThat(text).contains("🆔 404");

        System.out.println("\n=== Telegram message (expired list for user) ===\n" + text + "\n");
    }

    @Test
    void handlePendingSubmissions_nonePendingAndNoneExpired_sendsCongrats() throws Exception {
        Long staffId = STAFF1_ID;

        when(discordService.findByStatus(Status.PENDING)).thenReturn(Optional.of(new ArrayList<>()));
        when(discordService.findByStatus(Status.EXPIRED)).thenReturn(Optional.of(new ArrayList<>()));
        when(discordService.findByStatus(Status.APPROVED_REVISION)).thenReturn(Optional.of(new ArrayList<>()));

        ArgumentCaptor<SendMessage> sendCaptor = ArgumentCaptor.forClass(SendMessage.class);

        submissionsService.handlePendingSubmissions(staffId);

        verify(bot).execute(sendCaptor.capture());
        String text = sendCaptor.getValue().getText();
        assertThat(text)
                .contains("Поздравляем!");

        System.out.println("\n=== Telegram message (no pending/expired) ===\n" + text + "\n");
    }

    // ========== REVISION FEATURE TESTS ==========

    @Test
    void decideSubmission_moreApprovesThanDeclines_noRevision_approves() {
        Long ticketId = 501L;
        DiscordSubmission submission = createDiscordSubmission(ticketId, Status.PENDING);
        TelegramSubmissionPost post = createTelegramPost(ticketId, new ArrayList<>(), new ArrayList<>());

        when(discordService.findByTicketId(ticketId)).thenReturn(Optional.of(submission));
        when(telegramService.findByTicketId(ticketId)).thenReturn(Optional.of(post));

        // 2 approves, 1 decline, 0 revision -> should approve
        submissionsService.decideSubmission(ticketId, 2, 1, 0);

        verify(discordService).updateDiscordSubmissionStatus(ticketId, Status.APPROVED);
        System.out.println("\n=== decideSubmission: 2 approves, 1 decline, 0 revision -> APPROVED ===");
    }

    @Test
    void decideSubmission_approvePlusRevisionMoreThanDecline_approvesWithRevision() {
        Long ticketId = 502L;
        DiscordSubmission submission = createDiscordSubmission(ticketId, Status.PENDING);
        TelegramSubmissionPost post = createTelegramPost(ticketId, new ArrayList<>(), new ArrayList<>());

        when(discordService.findByTicketId(ticketId)).thenReturn(Optional.of(submission));
        when(telegramService.findByTicketId(ticketId)).thenReturn(Optional.of(post));

        // 1 approve, 1 decline, 1 revision -> approve + revision > decline ->
        // APPROVED_REVISION
        submissionsService.decideSubmission(ticketId, 1, 1, 1);

        verify(discordService).updateDiscordSubmissionStatus(ticketId, Status.APPROVED_REVISION);
        System.out.println("\n=== decideSubmission: 1 approve, 1 decline, 1 revision -> APPROVED_REVISION ===");
    }

    @Test
    void decideSubmission_onlyRevisionVotes_approvesWithRevision() {
        Long ticketId = 503L;
        DiscordSubmission submission = createDiscordSubmission(ticketId, Status.PENDING);
        TelegramSubmissionPost post = createTelegramPost(ticketId, new ArrayList<>(), new ArrayList<>());

        when(discordService.findByTicketId(ticketId)).thenReturn(Optional.of(submission));
        when(telegramService.findByTicketId(ticketId)).thenReturn(Optional.of(post));

        // 0 approve, 0 decline, 2 revision -> revision > decline -> APPROVED_REVISION
        submissionsService.decideSubmission(ticketId, 0, 0, 2);

        verify(discordService).updateDiscordSubmissionStatus(ticketId, Status.APPROVED_REVISION);
        System.out.println("\n=== decideSubmission: 0 approve, 0 decline, 2 revision -> APPROVED_REVISION ===");
    }

    @Test
    void decideSubmission_moreDeclinesThanApproveAndRevision_declines() {
        Long ticketId = 504L;
        DiscordSubmission submission = createDiscordSubmission(ticketId, Status.PENDING);
        TelegramSubmissionPost post = createTelegramPost(ticketId, new ArrayList<>(), new ArrayList<>());

        when(discordService.findByTicketId(ticketId)).thenReturn(Optional.of(submission));
        when(telegramService.findByTicketId(ticketId)).thenReturn(Optional.of(post));
        when(aiService.queryAI(anyString())).thenReturn("AI generated summary");

        // 1 approve, 2 decline, 0 revision -> decline wins -> DECLINED
        submissionsService.decideSubmission(ticketId, 1, 2, 0);

        verify(discordService).updateDiscordSubmissionStatus(ticketId, Status.DECLINED);
        System.out.println("\n=== decideSubmission: 1 approve, 2 decline, 0 revision -> DECLINED ===");
    }

    @Test
    void handlePendingSubmissions_showsApprovedRevisionSubmissions() throws Exception {
        Long staffId = STAFF1_ID;

        // No pending submissions
        when(discordService.findByStatus(Status.PENDING)).thenReturn(Optional.of(new ArrayList<>()));

        // Setup WebClient mock for expired (empty)
        setupWebClientMock(Flux.empty());

        // One approved revision submission awaiting revision text
        DiscordSubmission revisionSubmission = createDiscordSubmission(605L, Status.APPROVED_REVISION);
        when(discordService.findByStatus(Status.APPROVED_REVISION))
                .thenReturn(Optional.of(List.of(revisionSubmission)));

        // Staff has not provided revision text (no vote or comment by staff)
        TelegramSubmissionPost post = createTelegramPost(605L, new ArrayList<>(), new ArrayList<>());
        when(telegramService.findByTicketId(605L)).thenReturn(Optional.of(post));

        ArgumentCaptor<SendMessage> sendCaptor = ArgumentCaptor.forClass(SendMessage.class);

        submissionsService.handlePendingSubmissions(staffId);

        verify(bot).execute(sendCaptor.capture());
        String text = sendCaptor.getValue().getText();
        assertThat(text)
                .contains("🔧 Список всех сабмитов, которые требуют доработки")
                .contains("🆔 605");

        System.out.println("\n=== Telegram message (approved revision submissions) ===\n" + text + "\n");
    }

    @Test
    void extractTicketIdFromPostMessage_validMessage_extractsId() {
        String message = "✅ Сабмит принят с доработкой.\n\n🆔 12345\n🔗 https://example.com";

        Long ticketId = submissionsService.extractTicketIdFromPostMessage(message);

        assertThat(ticketId).isEqualTo(12345L);
        System.out.println("\n=== extractTicketIdFromPostMessage: extracted " + ticketId + " ===");
    }
}
