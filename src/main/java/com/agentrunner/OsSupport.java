package com.agentrunner;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/** OS detection and PATH helpers shared by process launch code. */
final class OsSupport {
  private OsSupport() {}

  static boolean isWindows() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
  }

  static boolean isLinux() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux");
  }

  /** Env key used for PATH on this OS (`Path` on Windows when already present, else `PATH`). */
  static String pathEnvKey(Map<String, String> env) {
    if (env.containsKey("Path")) {
      return "Path";
    }
    return "PATH";
  }

  /**
   * Ensure {@code git} is findable for worker processes. Windows LocalSystem often lacks Git;
   * Linux containers may only need common bin dirs when PATH is empty or stripped.
   */
  static void ensureGitOnPath(Map<String, String> env) {
    String key = pathEnvKey(env);
    String path = env.getOrDefault(key, "");
    String lower = path.toLowerCase(Locale.ROOT);

    if (isWindows()) {
      if (lower.contains("\\git\\cmd") || lower.contains("/git/cmd")) {
        return;
      }
      Path gitCmd = Path.of("C:\\Program Files\\Git\\cmd");
      if (Files.isDirectory(gitCmd)) {
        env.put(key, gitCmd + File.pathSeparator + path);
      }
      return;
    }

    // Unix: never inject Windows paths. Prepend common dirs only if git is not already on PATH.
    if (gitAlreadyOnPath(path)) {
      return;
    }
    StringBuilder prepend = new StringBuilder();
    for (String dir : new String[] {"/usr/bin", "/usr/local/bin"}) {
      if (Files.isExecutable(Path.of(dir, "git"))) {
        if (prepend.length() > 0) {
          prepend.append(File.pathSeparator);
        }
        prepend.append(dir);
      }
    }
    if (prepend.length() > 0) {
      env.put(key, path.isBlank() ? prepend.toString() : prepend + File.pathSeparator + path);
    }
  }

  private static boolean gitAlreadyOnPath(String path) {
    if (path == null || path.isBlank()) {
      return false;
    }
    for (String dir : path.split(File.pathSeparator)) {
      if (dir.isBlank()) {
        continue;
      }
      if (Files.isExecutable(Path.of(dir, "git"))) {
        return true;
      }
    }
    return false;
  }
}
