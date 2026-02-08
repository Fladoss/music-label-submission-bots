package com.musiclabel.telegrambot.telegram.entity;

import jakarta.persistence.*;
import jakarta.persistence.FetchType;
import lombok.*;
import java.util.List;

// todo add votes and users, timestamp and deadline

@Entity
@Table(name = "telegram_submission_posts")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class TelegramSubmissionPost {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ticket_id", unique = true, nullable = false)
    private Long ticketId;

    @Column(name = "message_id")
    private Integer messageId;

    @Column(name = "mirrored_message_id")
    private Integer mirroredMessageId;

    private String text;

    @OneToMany(mappedBy = "telegramSubmissionPost", fetch = FetchType.EAGER, cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Comment> comments;

    @OneToMany(mappedBy = "telegramSubmissionPost", fetch = FetchType.EAGER, cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Vote> votes;

    @Column(name = "reminder_sent_at_40_percent")
    private Boolean reminderSentAt40Percent;

    @Column(name = "reminder_sent_at_80_percent")
    private Boolean reminderSentAt80Percent;

    @Override
    public String toString() {
        return "TelegramSubmissionPost{" +
                "id=" + id +
                ", ticketId=" + ticketId +
                ", messageId=" + messageId +
                ", mirroredMessageId=" + mirroredMessageId +
                ", text='" + text + '\'' +
                ", comments=" + comments +
                ", votes=" + votes +
                ", reminderSentAt40Percent=" + reminderSentAt40Percent +
                ", reminderSentAt80Percent=" + reminderSentAt80Percent +
                '}';
    }
}
