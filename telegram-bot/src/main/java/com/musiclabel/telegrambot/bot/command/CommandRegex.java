package com.musiclabel.telegrambot.bot.command;

public enum CommandRegex {
    INSTANT_DECLINE_WITH_REPLY("\\/instadecline .+"),
    INSTANT_DECLINE_ALIAS_WITH_REPLY("\\/insd .+"),
    INSTANT_DECLINE_WITHOUT_REPLY("\\/instadecline \\d+ .+"),
    INSTANT_DECLINE_ALIAS_WITHOUT_REPLY("\\/insd \\d+ .+"),
    INFO_WITH_REPLY("\\/info"),
    INFO_ALIAS_WITH_REPLY("\\/i"),
    INFO_WITHOUT_REPLY("\\/info \\d+"),
    INFO_ALIAS_WITHOUT_REPLY("\\/i \\d+"),
    PENDING("\\/pending"),
    PENDING_ALIAS("\\/p"),
    APPROVE_WITH_REPLY("\\/approve .+"),
    APPROVE_ALIAS_WITH_REPLY("\\/a .+"),
    APPROVE_WITHOUT_REPLY("\\/approve \\d+ .+"),
    APPROVE_ALIAS_WITHOUT_REPLY("\\/a \\d+ .+"),
    DECLINE_WITH_REPLY("\\/decline .+"),
    DECLINE_ALIAS_WITH_REPLY("\\/d .+"),
    DECLINE_WITHOUT_REPLY("\\/decline \\d+ .+"),
    DECLINE_ALIAS_WITHOUT_REPLY("\\/d \\d+ .+"),
    APPROVE_REVISION_WITH_REPLY("\\/approve_revision .+"),
    APPROVE_REVISION_ALIAS_WITH_REPLY("\\/ar .+"),
    APPROVE_REVISION_WITHOUT_REPLY("\\/approve_revision \\d+ .+"),
    APPROVE_REVISION_ALIAS_WITHOUT_REPLY("\\/ar \\d+ .+"),
    PROVIDE_REVISION_WITH_REPLY("\\/provide_revision [\\s\\S]+"),
    PROVIDE_REVISION_ALIAS_WITH_REPLY("\\/pr [\\s\\S]+"),
    PROVIDE_REVISION_WITHOUT_REPLY("\\/provide_revision \\d+ [\\s\\S]+"),
    PROVIDE_REVISION_ALIAS_WITHOUT_REPLY("\\/pr \\d+ [\\s\\S]+"),
    HELP("\\/help"),
    HELP_ALIAS("\\/h"),
    UPDATE_HELP("\\/update help .+(\\n.*)*"),
    UPDATE_HELP_ALIAS("\\/uh .+(\\n.*)*");

    private final String regex;

    CommandRegex(String regex) {
        this.regex = regex;
    }

    public String getRegex() {
        return regex;
    }
}