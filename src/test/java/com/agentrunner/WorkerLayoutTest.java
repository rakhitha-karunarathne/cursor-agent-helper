package com.agentrunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkerLayoutTest {
  @TempDir Path stateDir;

  @Test
  void homesAreSiblingsUnderStateDirAndSanitizeTraversal() {
    WorkerLayout layout = new WorkerLayout(stateDir);

    assertEquals(stateDir.resolve("alpha"), layout.home("alpha"));
    assertEquals(stateDir.resolve("alpha").resolve("worker.json"), layout.workerJson("alpha"));
    assertEquals(stateDir.resolve("alpha").resolve("data"), layout.dataDir("alpha"));
    assertEquals(stateDir.resolve("alpha").resolve("out.log"), layout.outLog("alpha"));
    assertEquals(stateDir.resolve("alpha").resolve("err.log"), layout.errLog("alpha"));

    assertEquals(stateDir.resolve(".._other"), layout.home("../other"));
    assertTrue(layout.home("../other").startsWith(stateDir));
    assertEquals(stateDir.resolve("a_b"), layout.home("a/b"));
  }

  @Test
  void requireInsideHomeAllowsOwnLogsAndRejectsSiblingOrEscape() {
    WorkerLayout layout = new WorkerLayout(stateDir);

    Path out = layout.outLog("alpha");
    assertEquals(out.toAbsolutePath().normalize(), layout.requireInsideHome("alpha", out));

    Path sibling = layout.outLog("beta");
    assertThrows(IllegalArgumentException.class, () -> layout.requireInsideHome("alpha", sibling));

    Path escape = stateDir.resolve("alpha").resolve("..").resolve("beta").resolve("out.log");
    assertThrows(IllegalArgumentException.class, () -> layout.requireInsideHome("alpha", escape));
  }

  @Test
  void activeLogRejectsUnknownStream() {
    WorkerLayout layout = new WorkerLayout(stateDir);
    assertEquals(layout.outLog("w"), layout.activeLog("w", "out"));
    assertEquals(layout.errLog("w"), layout.activeLog("w", "err"));
    assertThrows(IllegalArgumentException.class, () -> layout.activeLog("w", "all"));
  }
}
