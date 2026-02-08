package com.musiclabel.discordbot.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;

import com.musiclabel.discordbot.entity.Status;

import java.io.Serializable;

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
