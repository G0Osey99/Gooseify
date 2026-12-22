package dev.gooseify.core.net;

import dev.gooseify.core.util.Json;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Whether GitHub has a newer Gooseify. Nothing about the player is sent. */
public final class Updates {
    private static final Pattern VERSION = Pattern.compile(
            "v?(\\d{1,6})\\.(\\d{1,6})\\.(\\d{1,6})(?:-beta\\.(\\d{1,6}))?(?:-(\\d{1,6})-g[0-9a-f]+)?(?:-dirty)?");
    private static final int FULL = Integer.MAX_VALUE;

    private Updates() {}

    // Major, minor, patch, beta number (a full release beats every beta of it), commits since.
    private static Optional<int[]> parse(String s) {
        Matcher m = VERSION.matcher(s);
        if (!m.matches()) return Optional.empty();
        int[] missing = {0, 0, 0, FULL, 0};
        int[] out = new int[5];
        for (int i = 0; i < 5; ++i) out[i] = m.group(i + 1) == null ? missing[i] : Integer.parseInt(m.group(i + 1));
        return Optional.of(out);
    }

    /** The tag of the newest release that's newer than ours, or "". Betas are only offered to betas. */
    public static String newer(String ours, String releasesJson) {
        var mine = parse(ours);
        if (mine.isEmpty()) return "";
        int[] best = mine.get();
        String tag = "";
        for (var release : Json.items(Json.parse(releasesJson))) {
            String name = Json.str(release, "tag_name");
            var theirs = parse(name);
            if (theirs.isEmpty() || Json.bool(release, "draft", false)) continue;
            boolean beta = Json.bool(release, "prerelease", false) || theirs.get()[3] != FULL;
            if (beta && mine.get()[3] == FULL) continue;
            if (Arrays.compare(theirs.get(), best) > 0) {
                best = theirs.get();
                tag = name;
            }
        }
        return tag;
    }

    /** Asks GitHub. Blocking. Empty if GitHub didn't answer; "" if there's nothing newer. */
    public static Optional<String> fetch(Http http, String repository, String ours) {
        var reply = http.send(Http.Request.get("https://api.github.com/repos/" + repository + "/releases?per_page=20",
                Map.of("Accept", "application/vnd.github+json")));
        return reply.status() == 200 ? Optional.of(newer(ours, reply.body())) : Optional.empty();
    }
}
