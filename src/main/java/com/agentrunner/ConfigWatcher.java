package com.agentrunner;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Watches the config directory and coalesces noisy Windows FS events
 * into one reconcile burst after a short quiet period.
 */
public final class ConfigWatcher implements AutoCloseable {
  private static final Logger LOG = Logger.getLogger(ConfigWatcher.class.getName());
  private static final long DEBOUNCE_MS = 400;

  private final Path configDir;
  private final WorkerOrchestrator orchestrator;
  private final LogRotator logRotator;
  private final WatchService watchService;
  private final Map<String, Long> pending = new HashMap<>();
  private final Set<String> deleted = new HashSet<>();

  public ConfigWatcher(Path configDir, WorkerOrchestrator orchestrator, LogRotator logRotator)
      throws IOException {
    this.configDir = configDir;
    this.orchestrator = orchestrator;
    this.logRotator = logRotator;
    Files.createDirectories(configDir);
    this.watchService = FileSystems.getDefault().newWatchService();
    configDir.register(
        watchService,
        StandardWatchEventKinds.ENTRY_CREATE,
        StandardWatchEventKinds.ENTRY_MODIFY,
        StandardWatchEventKinds.ENTRY_DELETE
    );
  }

  public void run(long healthCheckSeconds) throws IOException, InterruptedException {
    long nextHealthCheck = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(healthCheckSeconds);
    while (!Thread.currentThread().isInterrupted()) {
      WatchKey key = watchService.poll(100, TimeUnit.MILLISECONDS);
      if (key != null) {
        for (WatchEvent<?> event : key.pollEvents()) {
          WatchEvent.Kind<?> kind = event.kind();
          if (kind == StandardWatchEventKinds.OVERFLOW) {
            orchestrator.reconcileAll();
            pending.clear();
            deleted.clear();
            continue;
          }
          Path relative = (Path) event.context();
          if (relative == null) {
            continue;
          }
          String fileName = relative.toString();
          if (!fileName.endsWith(".json") || fileName.startsWith(".")) {
            continue;
          }
          long now = System.currentTimeMillis();
          if (kind == StandardWatchEventKinds.ENTRY_DELETE) {
            deleted.add(fileName);
            pending.put(fileName, now);
          } else {
            deleted.remove(fileName);
            pending.put(fileName, now);
          }
        }
        key.reset();
      }

      flushReady();

      long now = System.currentTimeMillis();
      if (now >= nextHealthCheck) {
        orchestrator.reapDead();
        logRotator.maintain();
        nextHealthCheck = now + TimeUnit.SECONDS.toMillis(healthCheckSeconds);
      }
    }
  }

  private void flushReady() {
    long now = System.currentTimeMillis();
    Set<String> ready = new HashSet<>();
    for (Map.Entry<String, Long> entry : pending.entrySet()) {
      if (now - entry.getValue() >= DEBOUNCE_MS) {
        ready.add(entry.getKey());
      }
    }
    for (String fileName : ready) {
      pending.remove(fileName);
      Path file = configDir.resolve(fileName);
      try {
        if (deleted.remove(fileName) || !Files.exists(file)) {
          orchestrator.onConfigDeleted(file);
        } else {
          orchestrator.onConfigCreatedOrModified(file);
        }
      } catch (Exception e) {
        LOG.log(Level.SEVERE, "Failed handling change for " + fileName, e);
      }
    }
  }

  @Override
  public void close() throws IOException {
    watchService.close();
  }
}
