import java.nio.file.*;
public class InstalledModeProbe {
 public static void premain(String output) throws Exception {
  String result="packaged="+be.cookies.studio.core.distribution.LauncherUpdate.packaged()+"\napp-path="+System.getProperty("jpackage.app-path")+"\njava.home="+System.getProperty("java.home")+"\nclasspath="+System.getProperty("java.class.path");
  Files.writeString(Path.of(output),result);
  System.exit(0);
 }
}
