package com.agentrunner.admin;

import com.agentrunner.ConfigLoader;
import com.agentrunner.StateStore;
import com.agentrunner.WorkerConfig;
import com.agentrunner.WorkerLayout;
import com.agentrunner.WorkerRuntime;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Fleet admin operations over {@code config/workers/*.json} + {@code state/} + checkout — file/git only.
 */
final class FleetService {
  private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9._-]+");
  private static final ObjectMapper MAPPER = new ObjectMapper()
      .enable(SerializationFeature.INDENT_OUTPUT);
  private static final long GIT_TIMEOUT_SECONDS = 120;
  /** Default / documented example for {@code fleet.logs} tail lines. */
  static final int DEFAULT_LOG_TAIL = 500;
  /** Hard cap so a huge {@code tail=} cannot load unbounded content. */
  static final int MAX_LOG_TAIL = 5_000;

  private final Path configDir;
  private final Path workersDir;
  private final Path checkoutDir;
  private final Path stateDir;
  private final StateStore state;
  private final WorkerLayout layout;

  FleetService(Path configDir, Path stateDir) {
    this(configDir, stateDir, defaultCheckoutDir(configDir));
  }

  FleetService(Path configDir, Path stateDir, Path checkoutDir) {
    Objects.requireNonNull(configDir, "configDir");
    Objects.requireNonNull(stateDir, "stateDir");
    Objects.requireNonNull(checkoutDir, "checkoutDir");
    this.configDir = configDir.toAbsolutePath().normalize();
    this.checkoutDir = checkoutDir.toAbsolutePath().normalize();
    this.stateDir = stateDir.toAbsolutePath().normalize();
    this.state = new StateStore(this.stateDir);
    this.layout = new WorkerLayout(this.stateDir);
    try {
      this.workersDir = ConfigLoader.ensureWorkersDir(this.configDir);
    } catch (IOException e) {
      throw new IllegalStateException("Failed to create worker config dir under " + this.configDir, e);
    }
  }

  static Path defaultCheckoutDir(Path configDir) {
    Path absolute = configDir.toAbsolutePath().normalize();
    Path parent = absolute.getParent();
    if (parent == null) {
      throw new IllegalArgumentException("configDir has no parent for checkout sibling: " + absolute);
    }
    return parent.resolve("checkout");
  }

  List<Map<String, Object>> listAgents() throws IOException {
    Files.createDirectories(workersDir);
    ConfigLoader loader = new ConfigLoader(workersDir);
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

  /**
   * {@code fleet.create}: validate name, clone/fetch into {@code checkout/<name>}, write config.
   * Config is written only after a successful git step — never leaves an enabled worker for a failed clone.
   */
  Map<String, Object> createAgent(
      String name,
      String gitUrl,
      String branch,
      Boolean enabled,
      String apiKey,
      Boolean connectWorkspace
  ) throws IOException {
    String safe = requireValidName(name);
    if (gitUrl == null || gitUrl.isBlank()) {
      throw new IllegalArgumentException("gitUrl is required");
    }
    Path file = configFile(safe);
    if (Files.isRegularFile(file)) {
      throw new IllegalArgumentException("Agent already exists: " + safe);
    }

    Path target = checkoutDir.resolve(safe).toAbsolutePath().normalize();
    // Reject "." / ".." and any name that does not land as a direct child of checkout.
    if (!target.startsWith(checkoutDir) || !checkoutDir.equals(target.getParent())) {
      throw new IllegalArgumentException("Invalid agent name");
    }

    Files.createDirectories(checkoutDir);
    ensureCheckout(target, gitUrl.trim(), blankToNull(branch));

    boolean en = enabled == null || enabled;
    String key = blankToNull(apiKey);
    boolean connect = connectWorkspace != null && connectWorkspace;
    WorkerConfig config = new WorkerConfig(target.toString(), en, key, connect);
    writeConfigAtomic(file, config);

    Map<String, Object> out = new LinkedHashMap<>();
    out.put("name", safe);
    out.put("workDirectory", config.workDirectory());
    out.put("enabled", config.enabled());
    out.put("connectWorkspace", config.connectWorkspace());
    out.put("note", "Reconcile pending — helper picks up within ~1s");
    return out;
  }

  /**
   * {@code fleet.edit}: patch {@code enabled}, {@code work_directory}, {@code api_key},
   * and/or {@code connect_workspace}. Empty/blank {@code apiKey} leaves the stored key unchanged.
   * Name is immutable.
   */
  Map<String, Object> editAgent(
      String name,
      Boolean enabled,
      String workDirectory,
      String apiKey,
      Boolean connectWorkspace
  ) throws IOException {
    String safe = requireValidName(name);
    Path file = configFile(safe);
    if (!Files.isRegularFile(file)) {
      throw new IllegalArgumentException("Agent not found: " + safe);
    }
    WorkerConfig existing = MAPPER.readValue(file.toFile(), WorkerConfig.class);
    boolean nextEnabled = enabled != null ? enabled : existing.enabled();
    String nextWork = workDirectory != null ? workDirectory.trim() : existing.workDirectory();
    if (nextWork.isBlank()) {
      throw new IllegalArgumentException("work_directory is required");
    }
    // Blank apiKey means leave unchanged (never clear via empty patch).
    String nextKey = (apiKey != null && !apiKey.isBlank()) ? apiKey.trim() : existing.apiKey();
    boolean nextConnect =
        connectWorkspace != null ? connectWorkspace : existing.connectWorkspace();
    WorkerConfig updated = new WorkerConfig(nextWork, nextEnabled, nextKey, nextConnect);
    writeConfigAtomic(file, updated);
    WorkerRuntime runtime = state.load(safe).orElse(null);
    return toEditRow(safe, updated, runtime);
  }

  /**
   * {@code fleet.delete}: disable then remove config; optionally delete checkout tree
   * only when {@code work_directory} is under the checkout root.
   */
  Map<String, Object> deleteAgent(String name, boolean deleteCheckout) throws IOException {
    String safe = requireValidName(name);
    Path file = configFile(safe);
    if (!Files.isRegularFile(file)) {
      throw new IllegalArgumentException("Agent not found: " + safe);
    }
    WorkerConfig existing = MAPPER.readValue(file.toFile(), WorkerConfig.class);
    Path workPath = Path.of(existing.workDirectory()).toAbsolutePath().normalize();

    if (deleteCheckout && !isUnderCheckout(workPath)) {
      throw new IllegalArgumentException(
          "Checkout delete refused: work_directory is not under checkout root ("
              + checkoutDir
              + ")");
    }

    // Stop via config: disable first, then remove so reconcile does not restart.
    WorkerConfig disabled =
        new WorkerConfig(existing.workDirectory(), false, existing.apiKey(), existing.connectWorkspace());
    writeConfigAtomic(file, disabled);
    Files.deleteIfExists(file);

    boolean checkoutDeleted = false;
    if (deleteCheckout) {
      deleteRecursive(workPath);
      checkoutDeleted = true;
    }

    Map<String, Object> out = new LinkedHashMap<>();
    out.put("name", safe);
    out.put("configRemoved", true);
    out.put("checkoutDeleted", checkoutDeleted);
    return out;
  }

  boolean isUnderCheckout(Path workPath) {
    Path work = workPath.toAbsolutePath().normalize();
    Path root = checkoutDir;
    return work.startsWith(root) && !work.equals(root);
  }

  boolean isUnderCheckout(String workDirectory) {
    if (workDirectory == null || workDirectory.isBlank()) {
      return false;
    }
    return isUnderCheckout(Path.of(workDirectory));
  }

  /**
   * {@code fleet.logs}: tail of {@code state/<name>/out.log} or {@code err.log}.
   * Missing file → empty {@code content}. Path escape → {@link IllegalArgumentException}.
   *
   * @param stream {@code out} or {@code err} (null/blank → {@code out})
   * @param tail max lines (null → {@link #DEFAULT_LOG_TAIL}; capped at {@link #MAX_LOG_TAIL})
   */
  Map<String, Object> readLogs(String name, String stream, Integer tail) throws IOException {
    String safe = requireValidName(name);
    requireHomeInsideState(safe);

    String resolvedStream = (stream == null || stream.isBlank()) ? "out" : stream.trim();
    Path candidate;
    try {
      candidate = layout.activeLog(safe, resolvedStream);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("stream must be out or err");
    }

    Path logPath = layout.requireInsideHome(safe, candidate);
    int limit = resolveTail(tail);
    String content = "";
    if (Files.isRegularFile(logPath)) {
      content = tailLines(logPath, limit);
    }

    String relative = stateDir.relativize(logPath).toString().replace('\\', '/');
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("name", safe);
    out.put("stream", resolvedStream);
    out.put("path", relative);
    out.put("content", content);
    out.put("tail", limit);
    return out;
  }

  private void requireHomeInsideState(String name) {
    Path home = layout.home(name).toAbsolutePath().normalize();
    if (!home.startsWith(stateDir) || !stateDir.equals(home.getParent())) {
      throw new IllegalArgumentException("path escapes worker state home");
    }
  }

  static int resolveTail(Integer tail) {
    if (tail == null) {
      return DEFAULT_LOG_TAIL;
    }
    if (tail < 1) {
      throw new IllegalArgumentException("tail must be a positive integer");
    }
    return Math.min(tail, MAX_LOG_TAIL);
  }

  private static String tailLines(Path file, int limit) throws IOException {
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    if (lines.size() <= limit) {
      return String.join("\n", lines);
    }
    return String.join("\n", lines.subList(lines.size() - limit, lines.size()));
  }

  private void ensureCheckout(Path target, String gitUrl, String branch) throws IOException {
    if (isGitRepo(target)) {
      runGit(List.of("git", "-C", target.toString(), "fetch", "--all"), "git fetch failed");
      if (branch != null) {
        runGit(List.of("git", "-C", target.toString(), "checkout", branch), "git checkout failed");
      }
      return;
    }
    if (Files.exists(target)) {
      if (!isEmptyDir(target)) {
        throw new IOException("Checkout path exists but is not a git repo: " + target);
      }
    } else {
      Files.createDirectories(target.getParent());
    }
    List<String> clone = new ArrayList<>();
    clone.add("git");
    clone.add("clone");
    if (branch != null) {
      clone.add("-b");
      clone.add(branch);
    }
    clone.add(gitUrl);
    clone.add(target.toString());
    try {
      runGit(clone, "git clone failed");
    } catch (IOException e) {
      // Do not write config; drop a partial non-repo tree so a retry can clone cleanly.
      cleanupFailedClone(target);
      throw e;
    }
  }

  private static void cleanupFailedClone(Path target) {
    try {
      if (Files.exists(target) && !isGitRepo(target)) {
        deleteRecursive(target);
      }
    } catch (Exception ignored) {
      // best-effort; config was never written
    }
  }

  private static boolean isGitRepo(Path dir) {
    if (!Files.isDirectory(dir)) {
      return false;
    }
    try {
      runGit(List.of("git", "-C", dir.toString(), "rev-parse", "--git-dir"), "not a git repo");
      return true;
    } catch (IOException e) {
      return false;
    }
  }

  private static boolean isEmptyDir(Path dir) throws IOException {
    if (!Files.isDirectory(dir)) {
      return false;
    }
    try (var stream = Files.list(dir)) {
      return stream.findAny().isEmpty();
    }
  }

  private static void runGit(List<String> command, String failurePrefix) throws IOException {
    ProcessBuilder pb = new ProcessBuilder(command);
    pb.redirectErrorStream(true);
    Process process;
    try {
      process = pb.start();
    } catch (IOException e) {
      throw new IOException(failurePrefix + ": git not available on PATH (" + e.getMessage() + ")", e);
    }
    String output;
    try {
      output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
      if (!process.waitFor(GIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
        process.destroyForcibly();
        throw new IOException(failurePrefix + ": timed out");
      }
    } catch (InterruptedException e) {
      process.destroyForcibly();
      Thread.currentThread().interrupt();
      throw new IOException(failurePrefix + ": interrupted", e);
    }
    if (process.exitValue() != 0) {
      String detail = output.isEmpty() ? "exit " + process.exitValue() : output;
      throw new IOException(failurePrefix + ": " + detail);
    }
  }

  private static void deleteRecursive(Path root) throws IOException {
    if (!Files.exists(root)) {
      return;
    }
    try (var walk = Files.walk(root)) {
      List<Path> paths = walk.sorted((a, b) -> b.compareTo(a)).toList();
      for (Path p : paths) {
        Files.deleteIfExists(p);
      }
    }
  }

  private void writeConfigAtomic(Path file, WorkerConfig config) throws IOException {
    Files.createDirectories(workersDir);
    Path tmp = file.resolveSibling(file.getFileName().toString() + ".tmp");
    MAPPER.writeValue(tmp.toFile(), config);
    try {
      Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    } catch (java.nio.file.AtomicMoveNotSupportedException e) {
      Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  private Path configFile(String name) {
    return workersDir.resolve(name + ".json");
  }

  static String requireValidName(String name) {
    if (name == null || name.isBlank() || !NAME_PATTERN.matcher(name).matches()) {
      throw new IllegalArgumentException("Invalid agent name");
    }
    return name;
  }

  private static String blankToNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }

  private Map<String, Object> toListRow(String name, WorkerConfig config, WorkerRuntime runtime) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("name", name);
    row.put("workDirectory", config.workDirectory());
    row.put("enabled", config.enabled());
    row.put("running", isRunning(runtime));
    row.put("hasApiKey", hasApiKey(config));
    row.put("connectWorkspace", config.connectWorkspace());
    row.put("canDeleteCheckout", isUnderCheckout(config.workDirectory()));
    return row;
  }

  private static Map<String, Object> toEditRow(String name, WorkerConfig config, WorkerRuntime runtime) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("name", name);
    row.put("workDirectory", config.workDirectory());
    row.put("enabled", config.enabled());
    row.put("hasApiKey", hasApiKey(config));
    row.put("connectWorkspace", config.connectWorkspace());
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
