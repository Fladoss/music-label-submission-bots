package com.musiclabel.discordbot.service;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.managers.channel.concrete.TextChannelManager;
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import com.musiclabel.discordbot.dto.DiscordSubmissionDTO;
import com.musiclabel.discordbot.entity.Status;

import net.dv8tion.jda.api.entities.MessageEmbed;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Unit tests for DiscordBotService, focusing on the revision feature.
 */
class DiscordBotServiceTest {

    @Mock
    private JDA jda;
    @Mock
    private DiscordSubmissionService discordSubmissionService;
    @Mock
    private TextChannel textChannel;
    @Mock
    private MessageCreateAction messageCreateAction;
    @Mock
    private TextChannelManager textChannelManager;
    @Mock
    private AuditableRestAction<Void> auditableRestAction;

    private DiscordBotService discordBotService;

    private static final Long TEST_CHANNEL_ID = 123456789L;
    private static final Long TEST_USER_ID = 987654321L;
    private static final Long TEST_TICKET_ID = 42L;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        discordBotService = new DiscordBotService(jda, discordSubmissionService);

        // Common mock setup
        when(jda.getTextChannelById(TEST_CHANNEL_ID)).thenReturn(textChannel);
        when(textChannel.getName()).thenReturn("test-channel");
        when(textChannel.getManager()).thenReturn(textChannelManager);
        when(textChannelManager.setName(anyString())).thenReturn(textChannelManager);

        // Mock queue() to execute immediately
        doAnswer(invocation -> {
            Consumer<Void> success = invocation.getArgument(0);
            if (success != null)
                success.accept(null);
            return null;
        }).when(textChannelManager).queue(any(), any());

        when(textChannel.sendMessageEmbeds(any(MessageEmbed.class))).thenReturn(messageCreateAction);
        doAnswer(invocation -> {
            Consumer<Object> success = invocation.getArgument(0);
            if (success != null)
                success.accept(null);
            return null;
        }).when(messageCreateAction).queue(any(), any());
    }

    // ========== APPROVED_REVISION Tests ==========

    @Test
    @DisplayName("sendDecisionToChannelOrArtist: APPROVED_REVISION sends correct embed")
    void sendDecision_approvedRevision_sendsCorrectEmbed() {
        DiscordSubmissionDTO dto = DiscordSubmissionDTO.builder()
                .ticketId(TEST_TICKET_ID)
                .artistId(TEST_USER_ID)
                .status(Status.APPROVED_REVISION)
                .channelId(TEST_CHANNEL_ID)
                .build();

        ArgumentCaptor<MessageEmbed> embedCaptor = ArgumentCaptor.forClass(MessageEmbed.class);

        discordBotService.sendDecisionToChannelOrArtist(dto);

        verify(textChannel).sendMessageEmbeds(embedCaptor.capture());
        MessageEmbed embed = embedCaptor.getValue();

        assertThat(embed.getTitle()).isEqualTo("Submission Approved, but needs some changes!");
        assertThat(embed.getDescription())
                .contains("your submission has been approved")
                .contains("wait for our message with the revision details");
        assertThat(embed.getColor().getRGB()).isEqualTo(-256); // Yellow color RGB

        System.out.println("\n=== APPROVED_REVISION Embed ===");
        System.out.println("Title: " + embed.getTitle());
        System.out.println("Description: " + embed.getDescription());
        System.out.println("Color: " + embed.getColor());
    }

    @Test
    @DisplayName("sendDecisionToChannelOrArtist: APPROVED_REVISION changes channel name with 🔧 prefix")
    void sendDecision_approvedRevision_changesChannelName() {
        DiscordSubmissionDTO dto = DiscordSubmissionDTO.builder()
                .ticketId(TEST_TICKET_ID)
                .artistId(TEST_USER_ID)
                .status(Status.APPROVED_REVISION)
                .channelId(TEST_CHANNEL_ID)
                .build();

        ArgumentCaptor<String> nameCaptor = ArgumentCaptor.forClass(String.class);

        discordBotService.sendDecisionToChannelOrArtist(dto);

        verify(textChannelManager).setName(nameCaptor.capture());
        assertThat(nameCaptor.getValue()).startsWith("🔧-");

        System.out.println("\n=== Channel renamed to: " + nameCaptor.getValue() + " ===");
    }

    // ========== APPROVED_REVISION_TO_SEND Tests ==========

    @Test
    @DisplayName("sendDecisionToChannelOrArtist: APPROVED_REVISION_TO_SEND includes revision comment")
    void sendDecision_approvedRevisionToSend_includesRevisionComment() {
        String revisionComment = "Please adjust the bass levels and re-export at 320kbps";

        DiscordSubmissionDTO dto = DiscordSubmissionDTO.builder()
                .ticketId(TEST_TICKET_ID)
                .artistId(TEST_USER_ID)
                .status(Status.APPROVED_REVISION_TO_SEND)
                .channelId(TEST_CHANNEL_ID)
                .revisionComment(revisionComment)
                .build();

        ArgumentCaptor<MessageEmbed> embedCaptor = ArgumentCaptor.forClass(MessageEmbed.class);

        discordBotService.sendDecisionToChannelOrArtist(dto);

        verify(textChannel).sendMessageEmbeds(embedCaptor.capture());
        MessageEmbed embed = embedCaptor.getValue();

        assertThat(embed.getTitle()).isEqualTo("We prepared a revision for this submission!");
        assertThat(embed.getFields())
                .anyMatch(field -> field.getName().equals("Message from our team")
                        && field.getValue().equals(revisionComment));

        System.out.println("\n=== APPROVED_REVISION_TO_SEND Embed ===");
        System.out.println("Title: " + embed.getTitle());
        System.out.println("Fields: " + embed.getFields());
    }

    @Test
    @DisplayName("sendDecisionToChannelOrArtist: APPROVED_REVISION_TO_SEND updates status to SENT")
    void sendDecision_approvedRevisionToSend_updatesStatusToSent() {
        DiscordSubmissionDTO dto = DiscordSubmissionDTO.builder()
                .ticketId(TEST_TICKET_ID)
                .artistId(TEST_USER_ID)
                .status(Status.APPROVED_REVISION_TO_SEND)
                .channelId(TEST_CHANNEL_ID)
                .revisionComment("Fix the intro")
                .build();

        discordBotService.sendDecisionToChannelOrArtist(dto);

        verify(discordSubmissionService).updateDiscordSubmissionStatus(
                TEST_TICKET_ID, Status.APPROVED_REVISION_SENT);

        System.out.println("\n=== Status updated to APPROVED_REVISION_SENT ===");
    }

    // ========== changeChannelNameOnDecision Tests ==========

    @ParameterizedTest
    @EnumSource(value = Status.class, names = { "APPROVED", "DECLINED", "EXPIRED", "APPROVED_REVISION" })
    @DisplayName("changeChannelNameOnDecision: applies correct prefix for each status")
    void changeChannelName_appliesCorrectPrefix(Status status) {
        discordBotService.changeChannelNameOnDecision(textChannel, status);

        ArgumentCaptor<String> nameCaptor = ArgumentCaptor.forClass(String.class);
        verify(textChannelManager).setName(nameCaptor.capture());

        String newName = nameCaptor.getValue();
        switch (status) {
            case APPROVED -> assertThat(newName).startsWith("✅-");
            case DECLINED -> assertThat(newName).startsWith("❌-");
            case EXPIRED -> assertThat(newName).startsWith("⌛-");
            case APPROVED_REVISION -> assertThat(newName).startsWith("🔧-");
            default -> {
            }
        }

        System.out.println("\n=== Status " + status + " -> Channel: " + newName + " ===");
    }

    // ========== Edge Cases ==========

    @Test
    @DisplayName("sendDecisionToChannelOrArtist: null channel does not throw")
    void sendDecision_nullChannel_logsError() {
        when(jda.getTextChannelById(999L)).thenReturn(null);

        DiscordSubmissionDTO dto = DiscordSubmissionDTO.builder()
                .ticketId(TEST_TICKET_ID)
                .artistId(TEST_USER_ID)
                .status(Status.APPROVED_REVISION)
                .channelId(999L)
                .build();

        // Should not throw, just log error
        discordBotService.sendDecisionToChannelOrArtist(dto);

        verify(textChannel, never()).sendMessageEmbeds(any(MessageEmbed.class));
    }

    @Test
    @DisplayName("DiscordSubmissionDTO: revisionComment field is properly set")
    void dto_revisionCommentField_isProperlySet() {
        String comment = "Please fix the mastering";

        DiscordSubmissionDTO dto = DiscordSubmissionDTO.builder()
                .ticketId(1L)
                .artistId(2L)
                .status(Status.APPROVED_REVISION_TO_SEND)
                .channelId(3L)
                .revisionComment(comment)
                .build();

        assertThat(dto.getRevisionComment()).isEqualTo(comment);
        assertThat(dto.getStatus()).isEqualTo(Status.APPROVED_REVISION_TO_SEND);
    }
}