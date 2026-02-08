package com.musiclabel.telegrambot.discord.entity;

import java.time.LocalDateTime;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "discord_submissions")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class DiscordSubmission {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @JsonProperty("ticket_id")
    @Column(name = "ticket_id")
    private Long ticketId;

    @JsonProperty("user_id")
    @Column(name = "artist_id")
    private Long artistId;

    @JsonProperty("artist_name")
    @Column(name = "artist_name")
    private String artistName;

    @JsonProperty("release_title")
    @Column(name = "release_title")
    private String releaseTitle;

    @JsonProperty("description")
    @Column(name = "description")
    private String description;

    @JsonProperty("link")
    @Column(name = "link")
    private String link;

    @Enumerated(EnumType.STRING)
    private Status status;

    @JsonProperty("ticket_channel_id")
    @Column(name = "channel_id")
    private Long channelId;

    @JsonProperty("timestamp")
    @Column(name = "timestamp")
    private LocalDateTime timestamp;

    @JsonProperty("deadline")
    @Column(name = "deadline")
    private LocalDateTime deadline;

    @JsonProperty("revision_comment")
    @Column(name = "revision_comment")
    private String revisionComment;

    public void setRevisionComment(String comment) {
        this.revisionComment = comment;
    }
}
