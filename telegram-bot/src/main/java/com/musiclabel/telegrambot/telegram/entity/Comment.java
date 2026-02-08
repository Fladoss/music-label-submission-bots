package com.musiclabel.telegrambot.telegram.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "comments", uniqueConstraints = {
        @UniqueConstraint(columnNames = { "user_id", "ticket_id" })
})
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class Comment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId; // ID of the staff user

    @Column(name = "comment", nullable = false)
    private String comment; // The staff user's comment

    @ManyToOne
    @JoinColumn(name = "ticket_id", referencedColumnName = "ticket_id", nullable = false)
    private TelegramSubmissionPost telegramSubmissionPost; // Reference to the submission
}
