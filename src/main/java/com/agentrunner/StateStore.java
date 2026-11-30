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
 * One human-readable JSON file per worker under the state directory,
 * plus an overview index.json for quick debugging.
 */
public final class StateStore {
  private final Path stateDir;

  public StateStore(Path stateDir) {
    this.stateDir = stateDir;
  }

  public void ensureDir() throws IOException {
    Files.createDirectories(stateDir);
  }

  public Map<String, WorkerRuntime> loadAll() throws IOException {
    ensureDir();
    Map<String, WorkerRuntime> out = new LinkedHashMap<>();
    try (Stream<Path> files = Files.list(stateDir)) {
      for (Path file : files.filter(p -> p.getFileName().toString().endsWith(".json"))
          .filter(p -> !p.getFileName().toString().equals("index.json"))
          .sorted()
          .toList()) {
        WorkerRuntime runtime = Json.MAPPER.readValue(file.toFile(), WorkerRuntime.class);
        out.put(runtime.name(), runtime);
      }
    }
    return out;
  }

  public Optional<WorkerRuntime> load(String name) throws IOException {
    Path file = workerFile(name);
    if (!Files.exists(file)) {
      return Optional.empty();
    }
    return Optional.of(Json.MAPPER.readValue(file.toFile(), WorkerRuntime.class));
  }

  public void save(WorkerRuntime runtime) throws IOException {
    ensureDir();
    Json.MAPPER.writeValue(workerFile(runtime.name()).toFile(), runtime);
    writeIndex();
  }

  public void remove(String name) throws IOException {
    Files.deleteIfExists(workerFile(name));
    writeIndex();
  }

  private Path workerFile(String name) {
    return stateDir.resolve(name + ".json");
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
    Json.MAPPER.writeValue(stateDir.resolve("index.json").toFile(), index);
  }
}
