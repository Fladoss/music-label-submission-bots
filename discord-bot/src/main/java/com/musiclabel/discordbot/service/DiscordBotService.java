package com.musiclabel.discordbot.service;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;

import java.awt.*;
import org.springframework.stereotype.Service;

import com.musiclabel.discordbot.dto.DiscordSubmissionDTO;
import com.musiclabel.discordbot.entity.Status;

import net.dv8tion.jda.api.interactions.components.buttons.Button;

@Service
@AllArgsConstructor
@Slf4j
public class DiscordBotService {
        private static final int EMBED_FIELD_MAX_LENGTH = 1024;
        private final JDA jda;
        private final DiscordSubmissionService discordSubmissionService;

        public void sendSubmissionForm(String channelId) {
                TextChannel channel = jda.getTextChannelById(channelId);

                if (channel == null) {
                        log.error("Could not find channel with ID: {}", channelId);
                        return;
                }

                MessageEmbed embed = new EmbedBuilder()
                                .setTitle("📀 Music Submission")
                                .setDescription(
                                                """
                                                                Hey! This form is for submitting demos/finished tracks for release considerations on the Music Label! If you have any questions, feel free to DM <@STAFF_ID> or <@STAFF_ID> here in Discord!
                                                                """)
                                .setColor(Color.WHITE)
                                .setFooter("xoxo Music Label Team 🦋")
                                .build();

                log.info("Sending submission message to channel: {}", channelId);

                Button submitButton = Button.primary("submit_form", "Send Submission")
                                .withEmoji(Emoji.fromUnicode("💌"));

                channel.sendMessageEmbeds(embed)
                                .setActionRow(submitButton)
                                .queue();
                log.info("Submission message sent to channel: {}", channelId);
        }

        public void sendDecisionToChannelOrArtist(DiscordSubmissionDTO submissionDTO) {
                Long channelId = submissionDTO.getChannelId();
                Long userId = submissionDTO.getArtistId();
                String aiSummary = submissionDTO.getAiSummary();

                TextChannel channel = jda.getTextChannelById(channelId);

                if (channel == null) {
                        log.error("Could not find channel with ID: {}", channelId);
                        return;
                }

                changeChannelNameOnDecision(channel, submissionDTO.getStatus());

                MessageEmbed embed;
                if (submissionDTO.getStatus() == Status.APPROVED) {
                        embed = new EmbedBuilder()
                                        .setColor(Color.GREEN)
                                        .setTitle("Submission Approved")
                                        .setDescription(
                                                        "Hello <@%d>, your submission has been approved! ✅\nPlease, wait for the message from our team! 💌"
                                                                        .formatted(userId))
                                        .setFooter("xoxo Music Label Team 🦋")
                                        .build();
                } else if (submissionDTO.getStatus() == Status.DECLINED
                                || submissionDTO.getStatus() == Status.INSTA_DECLINED) {
                        String linkToTrack = submissionDTO.getLink();
                        String linkToSubmit = "https://discord.com/channels/GUILD_ID/CHANNEL_ID/MESSAGE_ID";

                        embed = new EmbedBuilder()
                                        .setColor(Color.RED)
                                        .setTitle("Submission Declined")
                                        .setDescription(
                                                        "Hello <@%d>. We are sorry, but your submission has been declined. Don't worry, you can send another one anytime! 💞"
                                                                        .formatted(
                                                                                        userId))
                                        .addField("Reason", truncateFieldValue(aiSummary), false)
                                        .addField("Link to your submission", truncateFieldValue(linkToTrack), false)
                                        .addField("Submit link", linkToSubmit, false)
                                        .setFooter("xoxo Music Label Team 🦋")
                                        .build();
                        // First send a DM to the user
                        jda.openPrivateChannelById(userId)
                                        .flatMap(privateChannel -> privateChannel.sendMessageEmbeds(embed))
                                        .queue(
                                                        sendToDM -> {
                                                                log.info("DM sent successfully to user {}", userId);
                                                                // After DM is sent, delete the channel
                                                                channel.delete()
                                                                                .queue(
                                                                                                deleted -> log.info(
                                                                                                                "Channel {} deleted successfully",
                                                                                                                channelId),
                                                                                                errorDelete -> log
                                                                                                                .error("Failed to delete channel {}: {}",
                                                                                                                                channelId,
                                                                                                                                errorDelete.getMessage()));
                                                        },
                                                        errorInDM -> {
                                                                // if we failed to send a DM, send the message to the
                                                                // channel
                                                                log.error("Failed to send DM to user {}: {}", userId,
                                                                                errorInDM.getMessage());
                                                                channel.sendMessageEmbeds(embed).queue(
                                                                                sentToChannel -> log.info(
                                                                                                "Message sent successfully to channel {}!",
                                                                                                channelId),
                                                                                errorInChannel -> log.error(
                                                                                                "Failed to send message to channel {}: {}",
                                                                                                channelId,
                                                                                                errorInChannel.getMessage()));
                                                        });

                        return;
                } else if (submissionDTO.getStatus() == Status.EXPIRED) {
                        embed = new EmbedBuilder()
                                        .setColor(Color.YELLOW)
                                        .setTitle("Submission Expired")
                                        .setDescription(
                                                        "We are sorry <@%d>, we couldn't process your submission in time. 💔\nPlease, give us a little more time for this one!"
                                                                        .formatted(userId))
                                        .setFooter("xoxo Music Label Team 🦋")
                                        .build();
                } else if (submissionDTO.getStatus() == Status.APPROVED_REVISION) {
                        embed = new EmbedBuilder()
                                        .setColor(Color.YELLOW)
                                        .setTitle("Submission Approved, but needs some changes!")
                                        .setDescription(
                                                        "Hello <@%d>, your submission has been approved! ✅\nWe just need to make some changes to make it perfect! 🎨\nPlease, wait for our message with the revision details! 💌"
                                                                        .formatted(userId))
                                        .setFooter("xoxo Music Label Team 🦋")
                                        .build();
                } else if (submissionDTO.getStatus() == Status.APPROVED_REVISION_TO_SEND) {
                        embed = new EmbedBuilder()
                                        .setColor(Color.YELLOW)
                                        .setTitle("We prepared a revision for this submission!")
                                        .setDescription(
                                                        "Hello <@%d>, we prepared a revision for this submission! ✅\nPlease, read the details below, tell us what you think, and after the changes are made we will release it! 📀"
                                                                        .formatted(userId))
                                        .addField("Message from our team",
                                                        truncateFieldValue(submissionDTO.getRevisionComment()), false)
                                        .setFooter("xoxo Music Label Team 🦋")
                                        .build();
                } else {
                        log.error("Unknown status: {}", submissionDTO.getStatus());
                        return;
                }

                channel.sendMessageEmbeds(embed).queue(
                                success -> {
                                        log.info("Message sent successfully!");
                                        if (submissionDTO.getStatus() == Status.APPROVED_REVISION_TO_SEND) {
                                                discordSubmissionService.updateDiscordSubmissionStatus(
                                                                submissionDTO.getTicketId(),
                                                                Status.APPROVED_REVISION_SENT);
                                        }
                                        log.info("Submission status updated to {}", submissionDTO.getStatus());
                                },
                                error -> log.error("Failed to send message: {}", error.getMessage()));
        }

        // change the name of the channel by adding a tick for approve and a cross for
        // decline in the beginning of the name
        public void changeChannelNameOnDecision(TextChannel channel, Status status) {
                String prefix = "";

                if (status == Status.EXPIRED) {
                        prefix = "⌛";
                } else if (status == Status.APPROVED) {
                        prefix = "✅";
                } else if (status == Status.DECLINED || status == Status.INSTA_DECLINED) {
                        prefix = "❌";
                } else if (status == Status.APPROVED_REVISION) {
                        prefix = "🔧";
                } else if (status == Status.APPROVED_REVISION_TO_SEND) {
                        return; // already renamed
                } else if (status == Status.APPROVED_REVISION_SENT) {
                        return; // already renamed
                } else {
                        log.error("Unknown status: {}", status);
                        return;
                }

                String currentName = channel.getName();
                String newName;

                // Handle channels that already have a status prefix (e.g., expired → approved)
                if (currentName.startsWith("⌛")) {
                        newName = prefix + currentName.substring("⌛".length());
                } else {
                        newName = prefix + "-" + currentName;
                }

                channel.getManager().setName(newName).queue(
                                success -> log.info("Successfully renamed channel {} to {}", channel.getName(),
                                                newName),
                                error -> log.error("Failed to rename channel {}: {}", channel.getName(),
                                                error.getMessage()));
        }

        public void sendDetailsAfterSubmitting(TextChannel channel, String artist, String title, String link,
                        String desc,
                        User user) {
                log.info("Method sendSubmissionDetails called");

                MessageEmbed embed;

                if (desc == null || desc.isEmpty()) {
                        embed = new EmbedBuilder()
                                        .setTitle("💗 Submission Received!")
                                        .setDescription(
                                                        """
                                                                        Thank you for sending your submission to us!

                                                                        • Usually, we respond within 4-7 days.
                                                                        • You don't have to send the link in this chat twice.
                                                                        • Don't worry, we can see this channel! If we don't reply for more than 7 days, better to mention us! (<@STAFF_ID> / <@STAFF_ID>)
                                                                        """)
                                        .addField("Artist", artist, true)
                                        .setThumbnail("https://i.ibb.co/rxqmbY7/Simple-heart-cartoon.png?format=webp&quality=lossless")
                                        .addField("Title", title, true)
                                        .addField("Link", link, true)
                                        .setColor(Color.WHITE)
                                        .setFooter("xoxo Music Label Team 🦋")
                                        .build();
                } else {
                        // Handle description truncation if needed
                        if (desc.length() > 2048) {
                                log.info("Description is longer than 2048 characters, truncating...");
                                int descLength = desc.length();
                                int descLengthRemaining = descLength - 2048;
                                desc = desc.substring(0, 2048) + " (+" + descLengthRemaining + " symbols...)";
                        }

                        embed = new EmbedBuilder()
                                        .setTitle("💗 Submission Received!")
                                        .setDescription(
                                                        """
                                                                        Thank you for sending your submission to us!

                                                                        • Usually, we respond within 4-7 days.
                                                                        • You don't have to send the link in this chat twice.
                                                                        • Don't worry, we can see this channel! If we don't reply for more than 7 days, better to mention us! (<@STAFF_ID> / <@STAFF_ID>)
                                                                        """)
                                        .addField("Artist", truncateFieldValue(artist), true)
                                        .setThumbnail("https://i.ibb.co/rxqmbY7/Simple-heart-cartoon.png?format=webp&quality=lossless")
                                        .addField("Title", truncateFieldValue(title), true)
                                        .addField("Link", truncateFieldValue(link), true)
                                        .addField("Description", truncateFieldValue(desc), false)
                                        .setColor(Color.WHITE)
                                        .setFooter("xoxo Music Label Team 🦋")
                                        .build();
                }

                log.info("Embed with submission details built");

                Button closeButton = Button.danger("close_submission", "Close Submission");

                channel.sendMessageEmbeds(embed)
                                .setActionRow(closeButton)
                                .queue(success -> log.info("Message with submission details sent to channel"),
                                                error -> log.error("Failed to send message: {}", error.getMessage()));

                String staffAndUserMention = "New submission!\n<@&STAFF_ID> <@&STAFF_ID> "
                                + user.getAsMention();
                channel.sendMessage(staffAndUserMention).queue(
                                message -> {
                                        message.delete().queue();
                                        log.info("Staff and user mention sent to channel");
                                },
                                error -> log.error("Failed to send message: {}", error.getMessage()));
        }

        /**
         * Truncates a string to the maximum allowed length for Discord embed fields
         * (1024 chars).
         * Adds a truncation indicator if the value was shortened.
         */
        private String truncateFieldValue(String value) {
                if (value == null) {
                        return "";
                }
                if (value.length() <= EMBED_FIELD_MAX_LENGTH) {
                        return value;
                }
                int remaining = value.length() - (EMBED_FIELD_MAX_LENGTH - 20);
                return value.substring(0, EMBED_FIELD_MAX_LENGTH - 20) + "... (+" + remaining + " chars)";
        }
}
