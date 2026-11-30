package com.agentrunner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

public final class ConfigLoader {
  private final Path configDir;

  public ConfigLoader(Path configDir) {
    this.configDir = configDir;
  }

  public Map<String, LoadedConfig> loadAll() throws IOException {
    Files.createDirectories(configDir);
    Map<String, LoadedConfig> out = new LinkedHashMap<>();
    try (Stream<Path> files = Files.list(configDir)) {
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
