package com.agentrunner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * One human-readable JSON file per worker under {@code state/<name>/worker.json},
 * plus an overview {@code index.json} at the state root for quick debugging.
 */
public final class StateStore {
  private final WorkerLayout layout;

  public StateStore(Path stateDir) {
    this.layout = new WorkerLayout(stateDir);
  }

  public void ensureDir() throws IOException {
    Files.createDirectories(layout.stateDir());
  }

  public Map<String, WorkerRuntime> loadAll() throws IOException {
    ensureDir();
    Map<String, WorkerRuntime> out = new LinkedHashMap<>();
    try (Stream<Path> entries = Files.list(layout.stateDir())) {
      for (Path entry : entries.sorted().toList()) {
        String fileName = entry.getFileName().toString();
        if (Files.isDirectory(entry)) {
          Path workerJson = entry.resolve("worker.json");
          if (Files.isRegularFile(workerJson)) {
            putIfNamed(out, Json.MAPPER.readValue(workerJson.toFile(), WorkerRuntime.class));
          }
        } else if (isLegacyWorkerJson(fileName)) {
          // Legacy: state/<name>.json
          putIfNamed(out, Json.MAPPER.readValue(entry.toFile(), WorkerRuntime.class));
        }
      }
    }
    return out;
  }

  private static boolean isLegacyWorkerJson(String fileName) {
    // Skip index + admin auth (same state root; not worker runtime).
    return fileName.endsWith(".json")
        && !fileName.equals("index.json")
        && !fileName.equals("admin-auth.json");
  }

  private static void putIfNamed(Map<String, WorkerRuntime> out, WorkerRuntime runtime) {
    if (runtime.name() == null || runtime.name().isBlank()) {
      return;
    }
    out.putIfAbsent(runtime.name(), runtime);
  }

  public Optional<WorkerRuntime> load(String name) throws IOException {
    Path file = layout.workerJson(name);
    if (!Files.exists(file)) {
      file = layout.legacyWorkerJson(name);
    }
    if (!Files.exists(file)) {
      return Optional.empty();
    }
    return Optional.of(Json.MAPPER.readValue(file.toFile(), WorkerRuntime.class));
  }

  public void save(WorkerRuntime runtime) throws IOException {
    ensureDir();
    Path file = layout.workerJson(runtime.name());
    Files.createDirectories(file.getParent());
    Json.MAPPER.writeValue(file.toFile(), runtime);
    Files.deleteIfExists(layout.legacyWorkerJson(runtime.name()));
    writeIndex();
  }

  public void remove(String name) throws IOException {
    Files.deleteIfExists(layout.workerJson(name));
    Files.deleteIfExists(layout.legacyWorkerJson(name));
    writeIndex();
  }

  private void writeIndex() throws IOException {
    Map<String, WorkerRuntime> all = loadAll();
    Map<String, Object> index = new LinkedHashMap<>();
    index.put("updated_at", java.time.Instant.now().toString());
    index.put("worker_count", all.size());
    index.put(
        "workers",
        all.values().stream()
            .map(r -> {
              Map<String, Object> row = new LinkedHashMap<>();
              row.put("name", r.name());
              row.put("status", r.status());
              row.put("pid", r.pid());
              row.put("enabled", r.enabled());
              row.put("work_directory", r.workDirectory());
              return row;
            })
            .collect(Collectors.toList())
    );
    Json.MAPPER.writeValue(layout.stateDir().resolve("index.json").toFile(), index);
  }
}
