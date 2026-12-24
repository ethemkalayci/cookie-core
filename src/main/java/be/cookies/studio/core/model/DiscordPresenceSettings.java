package be.cookies.studio.core.model;

/** What the player agrees to show on their Discord profile. Everything is on by default. */
public record DiscordPresenceSettings(
        boolean enabled,
        boolean launcherActivity,
        boolean instanceName,
        boolean playTime,
        boolean minecraftVersion,
        boolean modLoader) {
    public static DiscordPresenceSettings defaults() {
        return new DiscordPresenceSettings(true, true, true, true, true, true);
    }
}
