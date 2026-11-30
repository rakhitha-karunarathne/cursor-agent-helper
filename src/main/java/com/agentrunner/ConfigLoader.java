package com.agentrunner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Loads worker JSON from a directory (normally {@code <config-dir>/workers}).
 */
public final class ConfigLoader {
  private static final Logger LOG = Logger.getLogger(ConfigLoader.class.getName());

  /** Subdirectory of {@code --config-dir} that holds worker {@code *.json} files. */
  public static final String WORKERS_SUBDIR = "workers";

  private final Path workersDir;

  public ConfigLoader(Path workersDir) {
    this.workersDir = workersDir;
  }

  public static Path workersDir(Path configDir) {
    return configDir.resolve(WORKERS_SUBDIR);
  }

  /** Ensures {@code workers/} exists; leaves other files under {@code configDir} alone. */
  public static Path ensureWorkersDir(Path configDir) throws IOException {
    Path workers = workersDir(configDir);
    Files.createDirectories(workers);
    if (!Files.isDirectory(configDir)) {
      return workers;
    }
    try (Stream<Path> entries = Files.list(configDir)) {
      for (Path entry : entries.toList()) {
        if (isWorkerFile(entry)) {
          LOG.warning(() -> "Ignoring " + entry.getFileName()
              + " at config root; worker JSON belongs in " + WORKERS_SUBDIR + "/");
        }
      }
    }
    return workers;
  }

  public Map<String, LoadedConfig> loadAll() throws IOException {
    Files.createDirectories(workersDir);
    Map<String, LoadedConfig> out = new LinkedHashMap<>();
    try (Stream<Path> files = Files.list(workersDir)) {
      for (Path file : files.filter(ConfigLoader::isWorkerFile).sorted().toList()) {
        String name = workerName(file);
        WorkerConfig config = Json.MAPPER.readValue(file.toFile(), WorkerConfig.class);
        out.put(name, new LoadedConfig(name, file, config));
      }
    }
    return out;
  }

  public LoadedConfig load(Path file) throws IOException {
    WorkerConfig config = Json.MAPPER.readValue(file.toFile(), WorkerConfig.class);
    return new LoadedConfig(workerName(file), file, config);
  }

  public static boolean isWorkerFile(Path path) {
    String name = path.getFileName().toString();
    return Files.isRegularFile(path) && name.endsWith(".json") && !name.startsWith(".");
  }

  public static String workerName(Path file) {
    String fileName = file.getFileName().toString();
    return fileName.substring(0, fileName.length() - ".json".length());
  }

  public record LoadedConfig(String name, Path file, WorkerConfig config) {}
}
