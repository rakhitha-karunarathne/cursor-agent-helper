package com.agentrunner;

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
  private final WorkerLayout layout;
  private final LogRotator logRotator;
  /** When non-blank, workers are spawned as this OS user (Linux/Docker). */
  private final String workerOsUser;

  public ProcessController(String agentCommand, Path stateDir) {
    this(agentCommand, stateDir, null);
  }

  public ProcessController(String agentCommand, Path stateDir, String workerOsUser) {
    this.agentCommand = agentCommand;
    this.layout = new WorkerLayout(stateDir);
    this.logRotator = new LogRotator(stateDir);
    this.workerOsUser = workerOsUser == null || workerOsUser.isBlank() ? null : workerOsUser.trim();
  }

  String workerOsUser() {
    return workerOsUser;
  }

  public LogRotator logRotator() {
    return logRotator;
  }

  public StartedProcess start(String name, String workDirectory, String apiKey) throws IOException {
    return start(name, workDirectory, apiKey, false);
  }

  public StartedProcess start(
      String name, String workDirectory, String apiKey, boolean connectWorkspace
  ) throws IOException {
    Path home = layout.home(name);
    Path dataDir = layout.dataDir(name).toAbsolutePath().normalize();
    Files.createDirectories(dataDir);

    Path stdout = layout.outLog(name);
    Path stderr = layout.errLog(name);
    Files.createDirectories(home);
    logRotator.rotateIfNeeded(stdout);
    logRotator.rotateIfNeeded(stderr);
    // Ensure log files exist before chown so the worker can append.
    if (!Files.exists(stdout)) {
      Files.createFile(stdout);
    }
    if (!Files.exists(stderr)) {
      Files.createFile(stderr);
    }

    // Stale lock after a hard kill blocks the next start for this data dir.
    Files.deleteIfExists(dataDir.resolve("worker.lock"));

    Path workDir = Path.of(workDirectory).toAbsolutePath().normalize();
    OsSupport.prepareWorkerWritablePaths(workerOsUser, home, workDir);

    List<String> command = buildCommand(name, workDirectory, dataDir.toString(), connectWorkspace);
    command = OsSupport.wrapAsWorkerUser(command, workerOsUser);
    ProcessBuilder pb = new ProcessBuilder(command);
    pb.directory(workDir.toFile());
    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(stdout.toFile()));
    pb.redirectError(ProcessBuilder.Redirect.appendTo(stderr.toFile()));

    Map<String, String> env = pb.environment();
    OsSupport.ensureGitOnPath(env);
    env.put("CURSOR_DATA_DIR", dataDir.toString());
    if (apiKey != null && !apiKey.isBlank()) {
      env.put("CURSOR_API_KEY", apiKey);
    }

    warnIfNoGitRemote(workDirectory);

    if (workerOsUser != null) {
      LOG.info(() -> "Starting worker " + name + " as OS user " + workerOsUser);
    }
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
    if (OsSupport.isWindows()) {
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
    return buildCommand(name, workDirectory, dataDir, false);
  }

  List<String> buildCommand(
      String name, String workDirectory, String dataDir, boolean connectWorkspace
  ) {
    List<String> command = new ArrayList<>();
    if (OsSupport.isWindows() && !agentCommand.toLowerCase(Locale.ROOT).endsWith(".exe")) {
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
    if (connectWorkspace) {
      command.add("--connect-workspace");
    }
    command.add("start");
    return command;
  }

  static void ensureGitOnPath(Map<String, String> env) {
    OsSupport.ensureGitOnPath(env);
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

  public record StartedProcess(long pid, String commandLine) {}
}
