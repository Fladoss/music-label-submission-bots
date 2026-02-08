package com.musiclabel.discordbot.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.musiclabel.discordbot.entity.DiscordSubmission;
import com.musiclabel.discordbot.entity.Status;

@Repository
public interface DiscordSubmissionRepository extends JpaRepository<DiscordSubmission, Long> {

    List<DiscordSubmission> findByStatus(Status status);
}
