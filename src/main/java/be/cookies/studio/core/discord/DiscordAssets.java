package be.cookies.studio.core.discord;

import java.util.Locale;

/** Keys of the pictures uploaded to the Discord Developer Portal. */
public final class DiscordAssets {
    public static final String LOGO = "cookies_core";
    public static final String VANILLA = "vanilla";

    private DiscordAssets() {}

    /**
     * Discord stores keys in lower case and replaces spaces with hyphens: the picture uploaded as
     * "goose world" only answers to "goose-world". Unusable keys give the Cookie Core logo.
     */
    public static String resolve(String key) {
        if (key == null) return LOGO;
        String value = key.strip().toLowerCase(Locale.ROOT).replace(' ', '-');
        return value.matches("[a-z0-9_-]{1,64}") ? value : LOGO;
    }
}
