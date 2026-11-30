package com.agentrunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkerOrchestratorTest {
  @TempDir Path temp;

  @Test
  void startsStopsAndRestartsOnWorkDirChange() throws Exception {
    Path configDir = temp.resolve("workers");
    Path stateDir = temp.resolve("state");
    Path workA = Files.createDirectories(temp.resolve("work-a"));
    Path workB = Files.createDirectories(temp.resolve("work-b"));
    Files.createDirectories(configDir);

    FakeProcesses processes = new FakeProcesses();
    WorkerOrchestrator orch = new WorkerOrchestrator(
        new ConfigLoader(configDir),
        new StateStore(stateDir),
        processes
    );

    Path config = configDir.resolve("alpha.json");
    Files.writeString(config, """
        {
          "work_directory": "%s",
          "enabled": true
        }
        """.formatted(jsonPath(workA)));

    orch.bootstrap();
    assertEquals(1, processes.starts.size());
    assertEquals(workA.toAbsolutePath().toString(), processes.starts.get(0).workDirectory());
    assertTrue(Files.exists(stateDir.resolve("alpha").resolve("worker.json")));

    Files.writeString(config, """
        {
          "work_directory": "%s",
          "enabled": true
        }
        """.formatted(jsonPath(workB)));
    orch.onConfigCreatedOrModified(config);
    assertEquals(1, processes.stops.size());
    assertEquals(2, processes.starts.size());
    assertEquals(workB.toAbsolutePath().toString(), processes.starts.get(1).workDirectory());

    Files.writeString(config, """
        {
          "work_directory": "%s",
          "enabled": false
        }
        """.formatted(jsonPath(workB)));
    orch.onConfigCreatedOrModified(config);
    assertEquals(2, processes.stops.size());
    assertFalse(Files.exists(stateDir.resolve("alpha").resolve("worker.json")));

    Files.delete(config);
    orch.onConfigDeleted(config);
    assertEquals(2, processes.stops.size());
  }

  @Test
  void buildCommandIncludesWorkerDirDataDirAndName() {
    ProcessController controller = new ProcessController("agent", temp.resolve("logs"));
    String work = Path.of("demo-work").toAbsolutePath().toString();
    String data = Path.of("demo-data").toAbsolutePath().toString();
    List<String> command = controller.buildCommand("demo", work, data);
    assertTrue(command.contains("worker"));
    assertTrue(command.contains("--worker-dir"));
    assertTrue(command.contains(work));
    assertTrue(command.contains("--data-dir"));
    assertTrue(command.contains(data));
    assertTrue(command.contains("--name"));
    assertTrue(command.contains("demo"));
    assertTrue(command.contains("start"));
    assertFalse(command.contains("--connect-workspace"));
  }

  @Test
  void buildCommandAddsConnectWorkspaceWhenEnabled() {
    ProcessController controller = new ProcessController("agent", temp.resolve("logs"));
    List<String> command = controller.buildCommand("demo", "/work", "/data", true);
    assertTrue(command.contains("--connect-workspace"));
    int flag = command.indexOf("--connect-workspace");
    int start = command.indexOf("start");
    assertTrue(flag > 0 && start > flag);
  }

  @Test
  void restartsOnConnectWorkspaceChange() throws Exception {
    Path configDir = temp.resolve("workers");
    Path stateDir = temp.resolve("state");
    Path work = Files.createDirectories(temp.resolve("work"));
    Files.createDirectories(configDir);

    FakeProcesses processes = new FakeProcesses();
    WorkerOrchestrator orch = new WorkerOrchestrator(
        new ConfigLoader(configDir),
        new StateStore(stateDir),
        processes
    );

    Path config = configDir.resolve("alpha.json");
    Files.writeString(config, """
        {
          "work_directory": "%s",
          "enabled": true,
          "connect_workspace": false
        }
        """.formatted(jsonPath(work)));
    orch.bootstrap();
    assertEquals(1, processes.starts.size());
    assertFalse(processes.starts.get(0).connectWorkspace());

    Files.writeString(config, """
        {
          "work_directory": "%s",
          "enabled": true,
          "connect_workspace": true
        }
        """.formatted(jsonPath(work)));
    orch.onConfigCreatedOrModified(config);
    assertEquals(1, processes.stops.size());
    assertEquals(2, processes.starts.size());
    assertTrue(processes.starts.get(1).connectWorkspace());
  }

  private static String jsonPath(Path path) {
    return path.toAbsolutePath().toString().replace("\\", "\\\\");
  }

  /** Test double that records start/stop without launching Cursor. */
  static final class FakeProcesses extends ProcessController {
    private final AtomicLong nextPid = new AtomicLong(1000);
    final List<Start> starts = new ArrayList<>();
    final List<Long> stops = new ArrayList<>();
    private final java.util.Set<Long> alive = new java.util.HashSet<>();

    FakeProcesses() {
      super("agent", Path.of("unused"));
    }

    @Override
    public StartedProcess start(String name, String workDirectory, String apiKey) {
      return start(name, workDirectory, apiKey, false);
    }

    @Override
    public StartedProcess start(
        String name, String workDirectory, String apiKey, boolean connectWorkspace
    ) {
      long pid = nextPid.getAndIncrement();
      alive.add(pid);
      starts.add(new Start(name, workDirectory, pid, apiKey, connectWorkspace));
      return new StartedProcess(pid, "fake " + name);
    }

    @Override
    public boolean isAlive(long pid) {
      return alive.contains(pid);
    }

    @Override
    public void stop(long pid) {
      alive.remove(pid);
      stops.add(pid);
    }

    record Start(
        String name, String workDirectory, long pid, String apiKey, boolean connectWorkspace
    ) {}
  }
}
