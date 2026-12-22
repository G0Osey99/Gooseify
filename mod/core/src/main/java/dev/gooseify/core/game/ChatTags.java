package dev.gooseify.core.game;

import dev.gooseify.core.parse.ChatLines;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.stats.Hypixel;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.stats.Playing;
import java.util.Optional;
import java.util.function.Supplier;

/** Which chat lines get a [FKDR] in front, and what goes there. */
final class ChatTags {
    private final Services services;
    private final Match match;
    private final Supplier<Playing> playing;

    ChatTags(Services services, Match match, Supplier<Playing> playing) {
        this.services = services;
        this.match = match;
        this.playing = playing;
    }

    /** The sender to tag, and asks for their stats if they're worth a request. */
    Optional<String> sender(String line) {
        String plain = ChatLines.clean(line), name = ChatLines.sender(plain);
        var settings = services.settings();
        if (!settings.chatTags() || name.isEmpty()) return Optional.empty();
        if (!ChatLines.isPrivate(plain)) {
            // Hypixel scrambles names in pregame lobbies, so its public chat has nobody to look up.
            if (match.place == Place.PREGAME) return Optional.empty();
            // Everyone who talks in a hub would cost a request, which your next lobby needs.
            if (match.place != Place.GAME && !settings.chatTagsInHubs()) {
                return known(services.player(name)) ? Optional.of(name) : Optional.empty();
            }
        }
        services.hypixel().request(name, Hypixel.Priority.CHAT);
        return Optional.of(name);
    }

    private static boolean known(PlayerStats s) {
        return s.resolved() || !Card.ownTag(s).isEmpty();
    }

    Optional<GooseifyCore.ChatTag> tag(String name) {
        PlayerStats s = services.player(name);
        if (s.state() == PlayerStats.State.PENDING && Card.ownTag(s).isEmpty()) return Optional.empty();
        var settings = services.settings();
        Playing now = playing.get();
        return Optional.of(new GooseifyCore.ChatTag(Card.chatTag(settings, s, now), Card.hover(settings, s, now)));
    }
}
