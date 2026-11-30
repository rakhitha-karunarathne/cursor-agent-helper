package com.agentrunner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class WorkerOrchestrator {
  private static final Logger LOG = Logger.getLogger(WorkerOrchestrator.class.getName());

  private final ConfigLoader configs;
  private final StateStore state;
  private final ProcessController processes;
  private final Map<String, WorkerRuntime> running = new ConcurrentHashMap<>();

  public WorkerOrchestrator(ConfigLoader configs, StateStore state, ProcessController processes) {
    this.configs = configs;
    this.state = state;
    this.processes = processes;
  }

  public synchronized void bootstrap() throws IOException, InterruptedException {
    Map<String, WorkerRuntime> previous = state.loadAll();
    for (WorkerRuntime runtime : previous.values()) {
      if (processes.isAlive(runtime.pid())) {
        running.put(runtime.name(), runtime);
        LOG.info(() -> "Adopted running worker " + runtime.name() + " pid=" + runtime.pid());
      } else {
        state.remove(runtime.name());
        LOG.info(() -> "Cleared stale state for " + runtime.name());
      }
    }
    reconcileAll();
  }

  public synchronized void reconcileAll() throws IOException, InterruptedException {
    Map<String, ConfigLoader.LoadedConfig> desired = configs.loadAll();
    Set<String> known = new HashSet<>();
    known.addAll(desired.keySet());
    known.addAll(running.keySet());

    for (String name : known) {
      ConfigLoader.LoadedConfig loaded = desired.get(name);
      if (loaded == null) {
        stopWorker(name, "config removed");
      } else {
        applyDesired(loaded);
      }
    }
    reapDead();
  }

  public synchronized void onConfigCreatedOrModified(Path file) throws IOException, InterruptedException {
    if (!ConfigLoader.isWorkerFile(file) || !Files.exists(file)) {
      return;
    }
    applyDesired(configs.load(file));
  }

  public synchronized void onConfigDeleted(Path file) throws IOException, InterruptedException {
    stopWorker(ConfigLoader.workerName(file), "config deleted");
  }

  public synchronized void reapDead() throws IOException {
    for (String name : Set.copyOf(running.keySet())) {
      WorkerRuntime runtime = running.get(name);
      if (runtime != null && !processes.isAlive(runtime.pid())) {
        running.remove(name);
        state.remove(name);
        LOG.warning(() -> "Worker " + name + " exited unexpectedly (pid " + runtime.pid() + ")");
      }
    }
  }

  /** Stop every tracked worker. Used when the supervisor shuts down (service, systemd, Docker, CLI). */
  public synchronized void stopAll() throws IOException, InterruptedException {
    for (String name : Set.copyOf(running.keySet())) {
      stopWorker(name, "supervisor stop");
    }
    for (WorkerRuntime leftover : state.loadAll().values()) {
      if (processes.isAlive(leftover.pid())) {
        processes.stop(leftover.pid());
      }
      state.remove(leftover.name());
    }
  }

  private void applyDesired(ConfigLoader.LoadedConfig loaded) throws IOException, InterruptedException {
    String name = loaded.name();
    WorkerConfig config = loaded.config();
    WorkerRuntime current = running.get(name);

    if (!config.enabled()) {
      stopWorker(name, "disabled");
      return;
    }

    if (current != null && processes.isAlive(current.pid())) {
      boolean sameDir = Objects.equals(current.workDirectory(), config.workDirectory());
      boolean sameAuth = Objects.equals(current.apiKeySource(), config.apiKeyFingerprint());
      boolean sameConnect = current.connectWorkspace() == config.connectWorkspace();
      if (sameDir && sameAuth && sameConnect) {
        return;
      }
      String reason;
      if (!sameDir) {
        reason = "work_directory changed";
      } else if (!sameConnect) {
        reason = "connect_workspace changed";
      } else {
        reason = "api_key changed";
      }
      stopWorker(name, reason);
    } else if (current != null) {
      running.remove(name);
      state.remove(name);
    }

    startWorker(loaded);
  }

  private void startWorker(ConfigLoader.LoadedConfig loaded) throws IOException {
    String name = loaded.name();
    WorkerConfig config = loaded.config();
    String workDirectory = config.workDirectory();
    if (!Files.isDirectory(Path.of(workDirectory))) {
      throw new IOException("work_directory does not exist for " + name + ": " + workDirectory);
    }

    String apiKey = ApiKeyResolver.resolve(config.apiKey());
    if (apiKey == null) {
      LOG.warning(() -> "No api_key for " + name
          + " (config / " + ApiKeyResolver.HELPER_ENV + " / " + ApiKeyResolver.CURSOR_ENV + ")");
    }

    ProcessController.StartedProcess started =
        processes.start(name, workDirectory, apiKey, config.connectWorkspace());
    WorkerRuntime runtime = WorkerRuntime.running(
        name,
        workDirectory,
        started.pid(),
        loaded.file().toAbsolutePath().toString(),
        started.commandLine(),
        config.apiKeyFingerprint(),
        config.connectWorkspace()
    );
    running.put(name, runtime);
    state.save(runtime);
    LOG.info(() -> "Started worker " + name + " pid=" + started.pid() + " dir=" + workDirectory);
  }

  private void stopWorker(String name, String reason) throws IOException, InterruptedException {
    WorkerRuntime current = running.remove(name);
    if (current == null) {
      state.load(name).ifPresent(stale -> {
        try {
          if (processes.isAlive(stale.pid())) {
            processes.stop(stale.pid());
          }
          state.remove(name);
        } catch (Exception e) {
          LOG.log(Level.WARNING, "Failed stopping stale worker " + name, e);
        }
      });
      return;
    }

    processes.stop(current.pid());
    state.remove(name);
    LOG.info(() -> "Stopped worker " + name + " (" + reason + ")");
  }
}
