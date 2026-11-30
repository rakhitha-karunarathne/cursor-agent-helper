package com.agentrunner;

import java.nio.file.Path;

/**
 * Per-worker tree under the state directory:
 *
 * <pre>
 *   state/
 *     index.json
 *     &lt;name&gt;/
 *       worker.json
 *       data/
 *       out.log
 *       err.log
 * </pre>
 */
public final class WorkerLayout {
  private final Path stateDir;

  public WorkerLayout(Path stateDir) {
    this.stateDir = stateDir;
  }

  public Path stateDir() {
    return stateDir;
  }

  public Path home(String name) {
    return stateDir.resolve(sanitize(name));
  }

  public Path workerJson(String name) {
    return home(name).resolve("worker.json");
  }

  /** Legacy flat state file {@code state/<name>.json}. */
  public Path legacyWorkerJson(String name) {
    return stateDir.resolve(name + ".json");
  }

  public Path dataDir(String name) {
    return home(name).resolve("data");
  }

  public Path outLog(String name) {
    return home(name).resolve("out.log");
  }

  public Path errLog(String name) {
    return home(name).resolve("err.log");
  }

  /** Active log for admin reads; {@code stream} is {@code out} or {@code err}. */
  public Path activeLog(String name, String stream) {
    return switch (stream) {
      case "out" -> outLog(name);
      case "err" -> errLog(name);
      default -> throw new IllegalArgumentException("stream must be out or err");
    };
  }

  /**
   * Rejects paths that escape the worker home after normalization (path traversal /
   * sibling workers). Used by admin log reads.
   */
  public Path requireInsideHome(String name, Path path) {
    Path homeNorm = home(name).toAbsolutePath().normalize();
    Path pathNorm = path.toAbsolutePath().normalize();
    if (!pathNorm.startsWith(homeNorm)) {
      throw new IllegalArgumentException("path escapes worker state home: " + path);
    }
    return pathNorm;
  }

  public static String sanitize(String name) {
    return name.replaceAll("[^a-zA-Z0-9._-]", "_");
  }
}
