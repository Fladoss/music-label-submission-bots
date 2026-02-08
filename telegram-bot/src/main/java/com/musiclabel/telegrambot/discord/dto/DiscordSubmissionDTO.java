package com.musiclabel.telegrambot.discord.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;

import com.musiclabel.telegrambot.discord.entity.Status;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DiscordSubmissionDTO implements Serializable {
    @NotNull
    Long ticketId;
    @NotNull
    Long artistId;
    @NotNull
    Status status;
    @NotNull
    Long channelId;
    String link;
    String aiSummary;
    String revisionComment;
}