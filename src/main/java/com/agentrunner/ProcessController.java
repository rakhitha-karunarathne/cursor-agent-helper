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

public class ProcessController {
  private final String agentCommand;
  private final Path logDir;
  private final Path workerDataRoot;
  private final LogRotator logRotator;

  public ProcessController(String agentCommand, Path logDir) {
    // logDir is normally <state>/log → data lives at <state>/data
    this(agentCommand, logDir, logDir.resolveSibling("data"));
  }

  public ProcessController(String agentCommand, Path logDir, Path workerDataRoot) {
    this.agentCommand = agentCommand;
    this.logDir = logDir;
    this.workerDataRoot = workerDataRoot;
    this.logRotator = new LogRotator(logDir);
  }

  public LogRotator logRotator() {
    return logRotator;
  }

  public StartedProcess start(String name, String workDirectory, String apiKey) throws IOException {
    Files.createDirectories(logDir);
    Path dataDir = workerDataRoot.resolve(sanitize(name)).toAbsolutePath().normalize();
    Files.createDirectories(dataDir);

    Path stdout = logDir.resolve(name + ".out.log");
    Path stderr = logDir.resolve(name + ".err.log");
    logRotator.rotateIfNeeded(stdout);
    logRotator.rotateIfNeeded(stderr);

    // Stale lock after a hard kill blocks the next start for this data dir.
    Files.deleteIfExists(dataDir.resolve("worker.lock"));

    List<String> command = buildCommand(name, workDirectory, dataDir.toString());
    ProcessBuilder pb = new ProcessBuilder(command);
    pb.directory(Path.of(workDirectory).toFile());
    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(stdout.toFile()));
    pb.redirectError(ProcessBuilder.Redirect.appendTo(stderr.toFile()));

    Map<String, String> env = pb.environment();
    ensureGitOnPath(env);
    env.put("CURSOR_DATA_DIR", dataDir.toString());
    if (apiKey != null && !apiKey.isBlank()) {
      env.put("CURSOR_API_KEY", apiKey);
    }

    warnIfNoGitRemote(workDirectory);

    Process process = pb.start();
    return new StartedProcess(process.pid(), String.join(" ", command));
  }

  public boolean isAlive(long pid) {
    return ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
  }

  public void stop(long pid) throws IOException, InterruptedException {
    if (!isAlive(pid)) {
      return;
    }
    if (isWindows()) {
      // Kill the whole tree — agent.cmd often spawns a child node process.
      new ProcessBuilder("taskkill", "/PID", Long.toString(pid), "/T", "/F")
          .redirectErrorStream(true)
          .start()
          .waitFor(15, TimeUnit.SECONDS);
    } else {
      ProcessHandle.of(pid).ifPresent(handle -> {
        handle.descendants().forEach(ProcessHandle::destroy);
        handle.destroy();
      });
      Thread.sleep(500);
      if (isAlive(pid)) {
        ProcessHandle.of(pid).ifPresent(handle -> {
          handle.descendants().forEach(ProcessHandle::destroyForcibly);
          handle.destroyForcibly();
        });
      }
    }
    logRotator.maintain();
  }

  List<String> buildCommand(String name, String workDirectory, String dataDir) {
    List<String> command = new ArrayList<>();
    if (isWindows() && !agentCommand.toLowerCase(Locale.ROOT).endsWith(".exe")) {
      command.add("cmd.exe");
      command.add("/c");
    }
    command.add(agentCommand);
    command.add("worker");
    command.add("--worker-dir");
    command.add(workDirectory);
    command.add("--data-dir");
    command.add(dataDir);
    command.add("--name");
    command.add(name);
    command.add("start");
    return command;
  }

  private static String sanitize(String name) {
    return name.replaceAll("[^a-zA-Z0-9._-]", "_");
  }

  /**
   * My Machines only enables a worker when it registered a git remote from
   * --worker-dir. LocalSystem services often lack Git on PATH, so remotes
   * never register and the picker shows repos: [].
   */
  static void ensureGitOnPath(Map<String, String> env) {
    String key = env.containsKey("Path") ? "Path" : "PATH";
    String path = env.getOrDefault(key, "");
    String lower = path.toLowerCase(Locale.ROOT);
    if (lower.contains("\\git\\cmd") || lower.contains("/git/cmd")) {
      return;
    }
    Path gitCmd = Path.of("C:\\Program Files\\Git\\cmd");
    if (Files.isDirectory(gitCmd)) {
      env.put(key, gitCmd + File.pathSeparator + path);
    }
  }

  private static void warnIfNoGitRemote(String workDirectory) {
    try {
      Process probe = new ProcessBuilder("git", "-C", workDirectory, "remote")
          .redirectErrorStream(true)
          .start();
      String out = new String(probe.getInputStream().readAllBytes()).trim();
      if (!probe.waitFor(10, TimeUnit.SECONDS) || probe.exitValue() != 0 || out.isEmpty()) {
        LOG.warning(() -> "No git remote in " + workDirectory
            + " — Cursor My Machines will show this worker grayed (repos: [])");
      }
    } catch (Exception e) {
      LOG.warning(() -> "Could not probe git remote in " + workDirectory + ": " + e.getMessage()
          + " — ensure Git is on PATH for the service account");
    }
  }

  private static final java.util.logging.Logger LOG =
      java.util.logging.Logger.getLogger(ProcessController.class.getName());

  private static boolean isWindows() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
  }

  public record StartedProcess(long pid, String commandLine) {}
}
