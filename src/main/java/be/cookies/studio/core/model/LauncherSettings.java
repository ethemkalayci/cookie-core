package be.cookies.studio.core.model;
import java.util.*;
public record LauncherSettings(String activeTheme, Map<String,CustomTheme> customThemes, int memoryMiB, String installDirectory, boolean reducedMotion, boolean reducedTransparency, String backgroundImage, DiscordPresenceSettings discord) {
    public LauncherSettings(String activeTheme, Map<String,CustomTheme> customThemes, int memoryMiB, String installDirectory, boolean reducedMotion, boolean reducedTransparency, String backgroundImage) { this(activeTheme,customThemes,memoryMiB,installDirectory,reducedMotion,reducedTransparency,backgroundImage,null); }
    public LauncherSettings(String activeTheme, Map<String,CustomTheme> customThemes, int memoryMiB, String installDirectory) { this(activeTheme,customThemes,memoryMiB,installDirectory,false,false); }
    public LauncherSettings(String activeTheme, Map<String,CustomTheme> customThemes, int memoryMiB, String installDirectory, boolean reducedMotion, boolean reducedTransparency) { this(activeTheme,customThemes,memoryMiB,installDirectory,reducedMotion,reducedTransparency,""); }
    public LauncherSettings background(String image){return new LauncherSettings(activeTheme,customThemes,memoryMiB,installDirectory,reducedMotion,reducedTransparency,image,discord);}
    public LauncherSettings discord(DiscordPresenceSettings value){return new LauncherSettings(activeTheme,customThemes,memoryMiB,installDirectory,reducedMotion,reducedTransparency,backgroundImage,value);}
    public LauncherSettings accessibility(boolean motion,boolean transparency){return new LauncherSettings(activeTheme,customThemes,memoryMiB,installDirectory,motion,transparency,backgroundImage,discord);}
    public record CustomTheme(String name, Theme base, Map<ThemeColor,String> colors) {
        public CustomTheme { colors=Map.copyOf(colors); }
    }
    public LauncherSettings { customThemes=Map.copyOf(customThemes); backgroundImage=Objects.requireNonNullElse(backgroundImage,""); discord=Objects.requireNonNullElseGet(discord,DiscordPresenceSettings::defaults); }
    public static LauncherSettings defaults(){return new LauncherSettings("AMETHYSTE",Map.of(),0,"");}
    public LauncherSettings appearance(String active,Map<String,CustomTheme> custom){return new LauncherSettings(active,custom,memoryMiB,installDirectory,reducedMotion,reducedTransparency,backgroundImage,discord);}
    public LauncherSettings minecraft(int ram,String path){return new LauncherSettings(activeTheme,customThemes,ram,path,reducedMotion,reducedTransparency,backgroundImage,discord);}
    public Map<ThemeColor,String> activeColors(){
        if(customThemes.containsKey(activeTheme))return customThemes.get(activeTheme).colors();
        try{return Theme.valueOf(activeTheme).colors();}catch(Exception e){return Theme.AMETHYSTE.colors();}
    }
}
