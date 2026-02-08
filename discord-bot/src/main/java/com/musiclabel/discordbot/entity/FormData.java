package com.musiclabel.discordbot.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.Embeddable;
import lombok.*;

@Embeddable
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class FormData {
    @JsonProperty(value = "Link to the track")
    private String link;
    @JsonProperty(value = "Description")
    private String description;
}
