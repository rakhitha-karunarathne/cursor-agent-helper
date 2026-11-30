package com.agentrunner;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/** OS detection and PATH helpers shared by process launch code. */
final class OsSupport {
  private static final Logger LOG = Logger.getLogger(OsSupport.class.getName());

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

  /**
   * When {@code workerOsUser} is set, wrap the agent command so it runs as that OS user.
   * Linux/Docker: {@code runuser -u <user> -- …}. Windows: not supported (throws).
   * Empty/null user leaves the command unchanged (isolation off).
   */
  static List<String> wrapAsWorkerUser(List<String> command, String workerOsUser) {
    if (workerOsUser == null || workerOsUser.isBlank()) {
      return command;
    }
    String user = requireDistinctWorkerUser(workerOsUser);
    if (isWindows()) {
      throw new IllegalStateException(
          "Worker OS isolation (--worker-os-user / WORKER_OS_USER) is not supported on Windows yet; "
              + "unset the flag or run without isolation.");
    }
    String runuser = resolveRunuser();
    if (runuser == null) {
      throw new IllegalStateException(
          "Worker OS isolation is enabled (user=" + user
              + ") but runuser was not found; install util-linux or unset WORKER_OS_USER.");
    }
    // -p/--preserve-environment keeps PATH and CURSOR_* after the user switch.
    List<String> wrapped = new ArrayList<>(command.size() + 5);
    wrapped.add(runuser);
    wrapped.add("-u");
    wrapped.add(user);
    wrapped.add("-p");
    wrapped.add("--");
    wrapped.addAll(command);
    return List.copyOf(wrapped);
  }

  /**
   * Ensure the worker principal can write its state home and work directory.
   * No-op when isolation is off. Fails loudly if {@code chown} cannot run.
   */
  static void prepareWorkerWritablePaths(String workerOsUser, Path stateHome, Path workDirectory)
      throws IOException {
    if (workerOsUser == null || workerOsUser.isBlank()) {
      return;
    }
    if (isWindows()) {
      throw new IllegalStateException(
          "Worker OS isolation is enabled but path preparation is not supported on Windows yet.");
    }
    String user = requireDistinctWorkerUser(workerOsUser);
    if (stateHome == null || !Files.isDirectory(stateHome)) {
      throw new IOException("Worker state home missing for isolation chown: " + stateHome);
    }
    if (workDirectory == null || !Files.isDirectory(workDirectory)) {
      throw new IOException("work_directory missing for isolation chown: " + workDirectory);
    }
    chownRecursive(user, stateHome);
    chownRecursive(user, workDirectory);
    LOG.info(() -> "Prepared worker paths for OS user " + user
        + " home=" + stateHome + " work=" + workDirectory);
  }

  /** Reject blank or same-as-helper users so isolation cannot silently no-op. */
  static String requireDistinctWorkerUser(String workerOsUser) {
    String user = workerOsUser.trim();
    if (user.isEmpty()) {
      throw new IllegalStateException("Worker OS user must be non-blank when isolation is enabled.");
    }
    String current = System.getProperty("user.name", "");
    if (!current.isBlank() && current.equalsIgnoreCase(user)) {
      throw new IllegalStateException(
          "WORKER_OS_USER / --worker-os-user (" + user
              + ") matches the helper process user; choose a distinct account (e.g. agentworker).");
    }
    return user;
  }

  static String resolveRunuser() {
    String path = System.getenv().getOrDefault("PATH", "");
    for (String dir : path.split(File.pathSeparator)) {
      if (dir.isBlank()) {
        continue;
      }
      Path candidate = Path.of(dir, "runuser");
      if (Files.isExecutable(candidate)) {
        return candidate.toString();
      }
    }
    for (String absolute : new String[] {"/usr/sbin/runuser", "/sbin/runuser", "/usr/bin/runuser"}) {
      if (Files.isExecutable(Path.of(absolute))) {
        return absolute;
      }
    }
    return null;
  }

  static boolean runuserAvailable() {
    return resolveRunuser() != null;
  }

  private static void chownRecursive(String user, Path path) throws IOException {
    List<String> cmd = List.of("chown", "-R", user + ":" + user, path.toAbsolutePath().toString());
    Process process = new ProcessBuilder(cmd)
        .redirectErrorStream(true)
        .start();
    String out;
    try {
      out = new String(process.getInputStream().readAllBytes()).trim();
      if (!process.waitFor(30, TimeUnit.SECONDS)) {
        process.destroyForcibly();
        throw new IOException("chown timed out for " + path);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException("chown interrupted for " + path, e);
    }
    if (process.exitValue() != 0) {
      throw new IOException("chown failed for " + path + " as " + user
          + (out.isEmpty() ? "" : ": " + out));
    }
  }
}
