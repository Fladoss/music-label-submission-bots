package com.musiclabel.discordbot.bot;

import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import net.dv8tion.jda.api.interactions.components.text.TextInput;
import net.dv8tion.jda.api.interactions.components.text.TextInputStyle;
import net.dv8tion.jda.api.interactions.modals.Modal;
import java.time.LocalDateTime;
import java.util.EnumSet;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import com.musiclabel.discordbot.entity.DiscordSubmission;
import com.musiclabel.discordbot.entity.Status;
import com.musiclabel.discordbot.service.DiscordBotService;
import com.musiclabel.discordbot.service.DiscordSubmissionService;
import com.musiclabel.discordbot.service.SubmissionsService;

@Component
@Slf4j
public class DiscordBot extends ListenerAdapter {

    private final String submissionsChannelId;

    private final SubmissionsService submissionsService;

    private final DiscordBotService discordBotService;

    private final DiscordSubmissionService discordSubmissionService;

    private final String musicLabelCategoryId;

    @Autowired
    public DiscordBot(
            @Value("${discord.submissions.channel.id}") String submissionsChannelId,
            @Value("${discord.music-label.category.id}") String musicLabelCategoryId,
            @Lazy SubmissionsService submissionsService,
            @Lazy DiscordBotService discordBotService,
            @Lazy DiscordSubmissionService discordSubmissionService) {
        this.submissionsChannelId = submissionsChannelId;
        this.musicLabelCategoryId = musicLabelCategoryId;
        this.submissionsService = submissionsService;
        this.discordBotService = discordBotService;
        this.discordSubmissionService = discordSubmissionService;
    }

    @Override
    public void onMessageReceived(@NotNull MessageReceivedEvent event) {
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        // Submit Form Button
        if (event.getComponentId().equals("submit_form")) {
            log.info("Submission form button clicked");
            Modal modal = Modal.create("submission_modal", "Submit Your Track")
                    .addActionRow(TextInput.create("submission_link", "Link to your submission", TextInputStyle.SHORT)
                            .setPlaceholder("private SoundCloud link is preferred").setRequired(true).build())
                    .addActionRow(TextInput.create("artist_name", "Artist Stage Name", TextInputStyle.SHORT)
                            .setPlaceholder("e.g. Hello Meteor").setRequired(true).build())
                    .addActionRow(TextInput.create("release_title", "Release Title", TextInputStyle.SHORT)
                            .setPlaceholder("e.g. The Autumn Clouds (can be changed later)").setRequired(true).build())
                    .addActionRow(TextInput.create("description", "Description", TextInputStyle.PARAGRAPH)
                            .setPlaceholder("optional").setRequired(false).build())
                    .build();
            log.info("Submission modal created");

            event.replyModal(modal).queue();
            log.info("Submission modal sent");
        }

        if (event.getComponentId().equals("close_submission")) {
            log.info("Close submission button clicked");
            event.reply("Are you sure you want to close this submission?")
                    .setEphemeral(true)
                    .addActionRow(Button.danger("confirm_close", "Close"))
                    .queue();
        }

        if (event.getComponentId().equals("confirm_close")) {
            log.info("Confirm close button clicked");
            TextChannel channel = event.getChannel().asTextChannel();
            channel.delete().queue();
            event.reply("Submission closed.").setEphemeral(true).queue();
            log.info("Submission closed");
        }
    }

    @Override
    public void onModalInteraction(ModalInteractionEvent event) {
        log.info("Modal submitted: {}", event.getModalId());
        if (event.getModalId().equals("submission_modal")) {
            log.info("Submission modal submitted");
            String submissionLink = event.getValue("submission_link").getAsString();
            String artistName = event.getValue("artist_name").getAsString();
            Long artistId = event.getUser().getIdLong();
            String releaseTitle = event.getValue("release_title").getAsString();
            String description = event.getValue("description").getAsString();

            Category category = event.getGuild().getCategoryById(musicLabelCategoryId);

            Long channelId = -1L;
            Long role1Id = -1L;
            Long role2Id = -1L;

            String tempChannelName = artistName + "-temp-channel";
            TextChannel channel = category.createTextChannel(tempChannelName)
                    .addPermissionOverride(event.getGuild().getPublicRole(), null, EnumSet.of(Permission.VIEW_CHANNEL))
                    .addPermissionOverride(event.getGuild().getRoleById(role1Id), null,
                            EnumSet.of(Permission.VIEW_CHANNEL))
                    .addPermissionOverride(event.getGuild().getRoleById(role2Id), null,
                            EnumSet.of(Permission.VIEW_CHANNEL))
                    .addPermissionOverride(event.getMember(),
                            EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY),
                            null)
                    .complete();

            channelId = channel.getIdLong();

            DiscordSubmission savedDiscordSubmission = buildAndSaveDiscordSubmission(submissionLink, artistName,
                    releaseTitle, description, artistId, channelId);

            String ticketId = savedDiscordSubmission.getTicketId().toString();
            String channelName = ticketId + "-cwsub-" + artistName;

            channel.getManager().setName(channelName).queue(
                    success -> log.info("Successfully renamed channel to {}", channelName),
                    error -> log.error("Failed to rename channel {}: {}", channel.getName(), error.getMessage()));

            discordBotService.sendDetailsAfterSubmitting(channel, artistName, releaseTitle, submissionLink, description,
                    event.getUser());

            event.reply("Your submission is sent! 💌 Check <#" + channelId + "> to follow along!").setEphemeral(true)
                    .queue();
            log.info("Submission details sent");

            submissionsService.notifyTelegram(savedDiscordSubmission);
            log.info("Submission details sent to telegram");
        }
    }

    private DiscordSubmission buildAndSaveDiscordSubmission(String submissionLink, String artistName,
            String releaseTitle, String description, Long artistId, Long channelId) {
        DiscordSubmission discordSubmission = DiscordSubmission.builder()
                .link(submissionLink)
                .artistName(artistName)
                .artistId(artistId)
                .releaseTitle(releaseTitle)
                .channelId(channelId)
                .description(description)
                .status(Status.PENDING)
                .timestamp(LocalDateTime.now())
                .deadline(LocalDateTime.now().plusDays(7))
                .build();
        return discordSubmissionService.saveDiscordSubmission(discordSubmission);
    }
}
