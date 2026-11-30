package com.agentrunner.admin;

import com.agentrunner.ConfigLoader;
import com.agentrunner.StateStore;
import com.agentrunner.WorkerConfig;
import com.agentrunner.WorkerRuntime;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Fleet admin operations over {@code config/*.json} + {@code state/} — file mutation only.
 */
final class FleetService {
  private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9._-]+");
  private static final ObjectMapper MAPPER = new ObjectMapper()
      .enable(SerializationFeature.INDENT_OUTPUT);

  private final Path configDir;
  private final StateStore state;

  FleetService(Path configDir, Path stateDir) {
    Objects.requireNonNull(configDir, "configDir");
    Objects.requireNonNull(stateDir, "stateDir");
    this.configDir = configDir.toAbsolutePath().normalize();
    this.state = new StateStore(stateDir.toAbsolutePath().normalize());
  }

  List<Map<String, Object>> listAgents() throws IOException {
    Files.createDirectories(configDir);
    ConfigLoader loader = new ConfigLoader(configDir);
    Map<String, WorkerRuntime> runtimes;
    try {
      runtimes = state.loadAll();
    } catch (IOException e) {
      runtimes = Map.of();
    }
    List<Map<String, Object>> agents = new ArrayList<>();
    for (ConfigLoader.LoadedConfig loaded : loader.loadAll().values()) {
      agents.add(toListRow(loaded.name(), loaded.config(), runtimes.get(loaded.name())));
    }
    return agents;
  }

  Map<String, Object> setEnabled(String name, boolean enabled) throws IOException {
    String safe = requireValidName(name);
    Path file = configFile(safe);
    if (!Files.isRegularFile(file)) {
      throw new IllegalArgumentException("Agent not found: " + safe);
    }
    WorkerConfig existing = MAPPER.readValue(file.toFile(), WorkerConfig.class);
    WorkerConfig updated = new WorkerConfig(existing.workDirectory(), enabled, existing.apiKey());
    Path tmp = file.resolveSibling(file.getFileName().toString() + ".tmp");
    MAPPER.writeValue(tmp.toFile(), updated);
    try {
      Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
          java.nio.file.StandardCopyOption.ATOMIC_MOVE);
    } catch (java.nio.file.AtomicMoveNotSupportedException e) {
      Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
    WorkerRuntime runtime = state.load(safe).orElse(null);
    return toEditRow(safe, updated, runtime);
  }

  private Path configFile(String name) {
    return configDir.resolve(name + ".json");
  }

  static String requireValidName(String name) {
    if (name == null || name.isBlank() || !NAME_PATTERN.matcher(name).matches()) {
      throw new IllegalArgumentException("Invalid agent name");
    }
    return name;
  }

  private static Map<String, Object> toListRow(String name, WorkerConfig config, WorkerRuntime runtime) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("name", name);
    row.put("workDirectory", config.workDirectory());
    row.put("enabled", config.enabled());
    row.put("running", isRunning(runtime));
    row.put("hasApiKey", hasApiKey(config));
    return row;
  }

  private static Map<String, Object> toEditRow(String name, WorkerConfig config, WorkerRuntime runtime) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("name", name);
    row.put("workDirectory", config.workDirectory());
    row.put("enabled", config.enabled());
    row.put("hasApiKey", hasApiKey(config));
    if (runtime != null) {
      row.put("running", isRunning(runtime));
    }
    return row;
  }

  private static boolean hasApiKey(WorkerConfig config) {
    return config.apiKey() != null && !config.apiKey().isBlank();
  }

  private static boolean isRunning(WorkerRuntime runtime) {
    return runtime != null && "running".equalsIgnoreCase(runtime.status());
  }
}
