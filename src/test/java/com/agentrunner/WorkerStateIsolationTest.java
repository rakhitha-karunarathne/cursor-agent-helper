package com.agentrunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Filesystem isolation: each worker owns {@code state/<name>/} and must not
 * share or overwrite another worker's home (layout for future OS-user ACLs).
 */
class WorkerStateIsolationTest {
  @TempDir Path temp;

  @Test
  void stateStoreKeepsWorkerJsonIsolatedPerHome() throws Exception {
    Path stateDir = Files.createDirectories(temp.resolve("state"));
    StateStore store = new StateStore(stateDir);
    WorkerLayout layout = new WorkerLayout(stateDir);

    store.save(runtime("alpha", "/work/a"));
    store.save(runtime("beta", "/work/b"));

    assertTrue(Files.isRegularFile(layout.workerJson("alpha")));
    assertTrue(Files.isRegularFile(layout.workerJson("beta")));
    assertFalse(Files.exists(stateDir.resolve("alpha.json")));
    assertFalse(Files.exists(layout.home("alpha").resolve("beta")));

    Map<String, WorkerRuntime> all = store.loadAll();
    assertEquals(2, all.size());
    assertEquals("/work/a", all.get("alpha").workDirectory());
    assertEquals("/work/b", all.get("beta").workDirectory());

    store.remove("alpha");
    assertFalse(Files.exists(layout.workerJson("alpha")));
    assertTrue(Files.isRegularFile(layout.workerJson("beta")));
    assertEquals(1, store.loadAll().size());
    assertTrue(store.load("beta").isPresent());
  }

  @Test
  void loadAllIgnoresAdminAuthJsonAtStateRoot() throws Exception {
    Path stateDir = Files.createDirectories(temp.resolve("state"));
    StateStore store = new StateStore(stateDir);
    Files.writeString(
        stateDir.resolve("admin-auth.json"),
        "{\"username\":\"admin\",\"mustChangePassword\":true}");
    store.save(runtime("alpha", "/work/a"));

    Map<String, WorkerRuntime> all = store.loadAll();
    assertEquals(1, all.size());
    assertTrue(all.containsKey("alpha"));
  }

  @Test
  void workerHomesKeepDataAndLogsInSeparateTrees() throws Exception {
    Path stateDir = Files.createDirectories(temp.resolve("state"));
    WorkerLayout layout = new WorkerLayout(stateDir);

    // Same directories ProcessController creates before spawn (no real agent — avoids Windows file locks).
    Files.createDirectories(layout.dataDir("alpha"));
    Files.createDirectories(layout.dataDir("beta"));
    Files.writeString(layout.outLog("alpha"), "alpha-out");
    Files.writeString(layout.outLog("beta"), "beta-out");
    Files.writeString(layout.errLog("alpha"), "alpha-err");
    Files.writeString(layout.errLog("beta"), "beta-err");

    assertEquals("alpha-out", Files.readString(layout.outLog("alpha")));
    assertEquals("beta-out", Files.readString(layout.outLog("beta")));
    assertEquals("alpha-err", Files.readString(layout.errLog("alpha")));
    assertEquals("beta-err", Files.readString(layout.errLog("beta")));

    assertFalse(layout.dataDir("alpha").equals(layout.dataDir("beta")));
    assertTrue(layout.dataDir("alpha").startsWith(layout.home("alpha")));
    assertTrue(layout.dataDir("beta").startsWith(layout.home("beta")));
    assertFalse(Files.exists(layout.home("alpha").resolve("out.log").resolveSibling("beta")));
    layout.requireInsideHome("alpha", layout.outLog("alpha"));
    assertFalse(layout.outLog("beta").startsWith(layout.home("alpha")));
  }

  @Test
  void logRotationInOneHomeDoesNotTouchSiblingWorkerLogs() throws Exception {
    Path stateDir = Files.createDirectories(temp.resolve("state"));
    WorkerLayout layout = new WorkerLayout(stateDir);

    Path alphaOut = layout.outLog("alpha");
    Path betaOut = layout.outLog("beta");
    Files.createDirectories(layout.home("alpha"));
    Files.createDirectories(layout.home("beta"));
    Files.write(alphaOut, new byte[(int) LogRotator.MAX_BYTES]);
    Files.writeString(betaOut, "keep-small");

    new LogRotator(stateDir).maintain();

    assertFalse(Files.exists(alphaOut) && Files.size(alphaOut) >= LogRotator.MAX_BYTES);
    assertTrue(Files.isRegularFile(betaOut));
    assertEquals("keep-small", Files.readString(betaOut));

    try (var files = Files.list(layout.home("alpha"))) {
      assertTrue(files.anyMatch(p -> p.getFileName().toString().contains(".old.log")));
    }
    try (var files = Files.list(layout.home("beta"))) {
      assertFalse(files.anyMatch(p -> p.getFileName().toString().contains(".old.log")));
    }
  }

  private static WorkerRuntime runtime(String name, String workDir) {
    return new WorkerRuntime(
        name,
        workDir,
        true,
        1L,
        Instant.parse("2026-11-30T00:00:00Z"),
        "running",
        name + ".json",
        "fake-cmd",
        "none",
        false
    );
  }
}
