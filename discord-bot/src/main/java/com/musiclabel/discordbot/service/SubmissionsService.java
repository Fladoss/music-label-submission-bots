package com.musiclabel.discordbot.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.musiclabel.discordbot.entity.DiscordSubmission;
import com.musiclabel.discordbot.entity.Status;
import com.musiclabel.discordbot.repository.DiscordSubmissionRepository;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.extern.jackson.Jacksonized;
import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@AllArgsConstructor
@Slf4j
@Jacksonized
@Builder
public class SubmissionsService {

    private final RabbitMQProducer producer;

    private final DiscordSubmissionRepository discordSubmissionRepository;

    private final ObjectMapper mapper;

    private final JDA jda;

    public void notifyTelegram(DiscordSubmission discordSubmission) {
        producer.sendDiscordSubmissionToTelegramBot(
                "submissions-exchange",
                "submissions-key",
                discordSubmission);
    }

    @Transactional
    public void saveDiscordSubmission(DiscordSubmission discordSubmission) {
        discordSubmissionRepository.save(discordSubmission);
    }

    // UNUSED
    @Transactional
    public void processRequest(String request) {
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

        try {
            DiscordSubmission discordSubmission = mapper.readValue(request, DiscordSubmission.class);

            discordSubmission.setStatus(Status.PENDING);

            // send a query to Telegram bot for it to post in a channel
            notifyTelegram(discordSubmission);

            discordSubmission.setTimestamp(LocalDateTime.now());
            discordSubmission.setDeadline(LocalDateTime.now().plusDays(7));

            // save submission in the database
            saveDiscordSubmission(discordSubmission);
        } catch (JsonProcessingException e) {
            log.error("Error processing request: {}", e.getMessage());
        } catch (Exception e) {
            log.error("Error processing request, unknown error: {}", e.getMessage());
        }
    }

    // todo introduce a fix for the submissions channel during the timeout
    public Boolean checkDiscordChannelExists(Long channelId) {
        GuildChannel channel = jda
                .getGuildChannelById(channelId);

        if (channel == null) {
            log.error("Channel with id {} not found", channelId);
            return false;
        } else {
            return true;
        }
    }

    public List<DiscordSubmission> getExpiredSubmissions() {
        List<DiscordSubmission> expiredSubmissions = new ArrayList<>();

        Guild guild = jda.getGuildById(817486849291190273L);

        List<Category> categories = guild.getCategories();

        for (Category category : categories) {
            if (category.getId().equals("931259949768671232")) {
                List<GuildChannel> channelsInCategory = category.getChannels();

                for (GuildChannel channel : channelsInCategory) {
                    log.info("Found channel in expired-submissions category: {}", channel.getName());

                    if (channel.getName().startsWith("⌛")) {
                        // get the submission id from the channel name using regex
                        String channelName = channel.getName();
                        String submissionId = null;

                        // Extract ID using regex - ⌛-ID-rest
                        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(".{1}-(\\d+)-.+");
                        java.util.regex.Matcher matcher = pattern.matcher(channelName);

                        if (matcher.matches()) {
                            submissionId = matcher.group(1);
                        } else {
                            log.warn("Channel name '{}' doesn't match expected pattern", channelName);
                            continue;
                        }

                        DiscordSubmission submission = discordSubmissionRepository
                                .findById(Long.parseLong(submissionId))
                                .orElseThrow(() -> new RuntimeException("Submission not found"));

                        expiredSubmissions.add(submission);
                    }
                }

                break; // No need to continue
            }
        }

        return expiredSubmissions;
    }
}
