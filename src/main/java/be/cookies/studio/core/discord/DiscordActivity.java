package be.cookies.studio.core.discord;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.time.Instant;

/** One immutable Rich Presence. Null fields are simply not sent. */
public record DiscordActivity(
        String details,
        String state,
        String largeImage,
        String largeText,
        String smallImage,
        String smallText,
        Instant since) {
    static final String BUTTON_LABEL = "Télécharger Cookie Core";
    static final String BUTTON_URL = "https://ethemkalayci.github.io/cookie-core-data/";
    private static final int MAX_TEXT = 128;

    public DiscordActivity {
        details = text(details);
        state = text(state);
        largeText = text(largeText);
        smallText = text(smallText);
        // The logo twice on the same card brings nothing.
        if (DiscordAssets.LOGO.equals(largeImage) && DiscordAssets.LOGO.equals(smallImage)) {
            smallImage = null;
            smallText = null;
        }
    }

    DiscordActivity withLogo() {
        return new DiscordActivity(
                details, state, DiscordAssets.LOGO, largeText, smallImage, smallText, since);
    }

    JsonObject json() {
        var root = new JsonObject();
        root.addProperty("type", 0);
        add(root, "details", details);
        add(root, "state", state);
        if (since != null) {
            var timestamps = new JsonObject();
            timestamps.addProperty("start", since.toEpochMilli());
            root.add("timestamps", timestamps);
        }
        var assets = new JsonObject();
        add(assets, "large_image", largeImage);
        add(assets, "large_text", largeText);
        add(assets, "small_image", smallImage);
        add(assets, "small_text", smallText);
        root.add("assets", assets);
        var button = new JsonObject();
        button.addProperty("label", BUTTON_LABEL);
        button.addProperty("url", BUTTON_URL);
        var buttons = new JsonArray();
        buttons.add(button);
        root.add("buttons", buttons);
        root.addProperty("instance", false);
        return root;
    }

    private static void add(JsonObject object, String key, String value) {
        if (value != null) object.addProperty(key, value);
    }

    /** Discord refuses texts under 2 or over 128 characters. */
    private static String text(String value) {
        if (value == null) return null;
        String clean = value.replaceAll("\\p{Cntrl}", " ").strip();
        if (clean.length() > MAX_TEXT) {
            int end = MAX_TEXT - 1;
            if (Character.isHighSurrogate(clean.charAt(end - 1))) end--;
            clean = clean.substring(0, end) + "…";
        }
        return clean.length() < 2 ? null : clean;
    }
}
