package com.agentrunner;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * Real process lifecycle against {@code mock-agent} (see docker/mock-agent.sh).
 * Enabled only when {@code RUN_LINUX_SMOKE=1} (set by {@code scripts/test-linux.sh}).
 */
@EnabledOnOs(OS.LINUX)
@EnabledIfEnvironmentVariable(named = "RUN_LINUX_SMOKE", matches = "1")
class WorkerLifecycleSmokeTest {
  @TempDir Path temp;

  @Test
  void startsAndStopsMockAgentFromConfig() throws Exception {
    assumeTrue(commandOnPath("mock-agent") || commandOnPath("agent"),
        "mock-agent (or agent) must be on PATH");

    Path configDir = Files.createDirectories(temp.resolve("config"));
    Path stateDir = Files.createDirectories(temp.resolve("state"));
    Path logDir = Files.createDirectories(stateDir.resolve("log"));
    Path work = Files.createDirectories(temp.resolve("work"));

    initGitWithRemote(work);

    String agentCmd = commandOnPath("mock-agent") ? "mock-agent" : "agent";
    ProcessController processes = new ProcessController(agentCmd, logDir, stateDir.resolve("data"));
    WorkerOrchestrator orch = new WorkerOrchestrator(
        new ConfigLoader(configDir),
        new StateStore(stateDir),
        processes
    );

    Path config = configDir.resolve("smoke.json");
    Files.writeString(config, """
        {
          "work_directory": "%s",
          "enabled": true
        }
        """.formatted(jsonPath(work)));

    orch.bootstrap();

    Path dataDir = stateDir.resolve("data").resolve("smoke");
    Path pidFile = dataDir.resolve("mock-agent.pid");
    assertTrue(waitFor(() -> Files.exists(pidFile), 10_000), "mock-agent pid file missing");
    long pid = Long.parseLong(Files.readString(pidFile).trim());
    assertTrue(processes.isAlive(pid), "mock-agent should be alive after bootstrap");

    Files.writeString(config, """
        {
          "work_directory": "%s",
          "enabled": false
        }
        """.formatted(jsonPath(work)));
    orch.onConfigCreatedOrModified(config);

    assertTrue(waitFor(() -> !processes.isAlive(pid), 10_000), "mock-agent should stop when disabled");
    assertFalse(Files.exists(stateDir.resolve("smoke.json")));
  }

  private static void initGitWithRemote(Path work) throws Exception {
    run(work, "git", "init");
    run(work, "git", "remote", "add", "origin", "https://example.com/demo.git");
  }

  private static void run(Path dir, String... cmd) throws Exception {
    Process p = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true).start();
    if (!p.waitFor(30, TimeUnit.SECONDS) || p.exitValue() != 0) {
      throw new IllegalStateException("Command failed: " + String.join(" ", cmd)
          + "\n" + new String(p.getInputStream().readAllBytes()));
    }
  }

  private static boolean commandOnPath(String name) {
    String path = System.getenv("PATH");
    if (path == null) {
      return false;
    }
    for (String dir : path.split(java.io.File.pathSeparator)) {
      if (Files.isExecutable(Path.of(dir, name))) {
        return true;
      }
    }
    return false;
  }

  private static boolean waitFor(Check check, long timeoutMs) throws InterruptedException {
    long deadline = System.currentTimeMillis() + timeoutMs;
    while (System.currentTimeMillis() < deadline) {
      if (check.ok()) {
        return true;
      }
      Thread.sleep(100);
    }
    return check.ok();
  }

  private static String jsonPath(Path path) {
    return path.toAbsolutePath().toString().replace("\\", "\\\\");
  }

  @FunctionalInterface
  private interface Check {
    boolean ok();
  }
}
