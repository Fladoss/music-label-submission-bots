package com.musiclabel.discordbot.controller;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.extern.jackson.Jacksonized;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import com.musiclabel.discordbot.entity.DiscordSubmission;
import com.musiclabel.discordbot.service.SubmissionsService;

@Controller
@RequestMapping("/api")
@AllArgsConstructor
@Slf4j
@Jacksonized
@Builder
public class SubmissionsController {

    private final SubmissionsService submissionsService;

    // UNUSED
    @PostMapping("/ticket")
    public ResponseEntity<String> postSubmission(@RequestBody String request) {
        log.info("Received request from Tickets integration: {}", request);

        submissionsService.processRequest(request);

        return ResponseEntity.ok("Successfully sent request to Telegram Bot.");
    }

    // check if the channel exists in Discord server
    @GetMapping("/check-channel-existence")
    public ResponseEntity<Boolean> checkDiscordChannelExists(@RequestParam Long channelId) {
        log.info("Received request from Telegram: check channel  in Discord with channel id: {}", channelId);

        return ResponseEntity.ok(submissionsService.checkDiscordChannelExists(channelId));
    }

    // get expired submissions from the Discord submissions database
    @GetMapping("/get-expired-submissions")
    public ResponseEntity<List<DiscordSubmission>> getExpiredSubmissions() {
        log.info("Received request from Telegram: get expired submissions");

        return ResponseEntity.ok(submissionsService.getExpiredSubmissions());
    }
}