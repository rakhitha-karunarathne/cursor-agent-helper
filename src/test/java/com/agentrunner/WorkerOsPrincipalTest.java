package com.agentrunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;

class WorkerOsPrincipalTest {
  @TempDir Path temp;

  @Test
  void wrapAsWorkerUserNoOpWhenUnset() {
    List<String> cmd = List.of("agent", "worker", "start");
    assertEquals(cmd, OsSupport.wrapAsWorkerUser(cmd, null));
    assertEquals(cmd, OsSupport.wrapAsWorkerUser(cmd, "  "));
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void wrapAsWorkerUserFailsLoudlyOnWindows() {
    List<String> cmd = List.of("agent", "worker", "start");
    IllegalStateException ex = assertThrows(
        IllegalStateException.class,
        () -> OsSupport.wrapAsWorkerUser(cmd, "agentworker"));
    assertTrue(ex.getMessage().contains("Windows"));
  }

  @Test
  @EnabledOnOs(OS.LINUX)
  void wrapAsWorkerUserPrefixesRunuserOnLinux() {
    List<String> cmd = List.of("agent", "worker", "start");
    if (!OsSupport.runuserAvailable()) {
      IllegalStateException ex = assertThrows(
          IllegalStateException.class,
          () -> OsSupport.wrapAsWorkerUser(cmd, "agentworker"));
      assertTrue(ex.getMessage().contains("runuser"));
      return;
    }
    // Skip if current JVM user is already agentworker (would be rejected as same-principal).
    String me = System.getProperty("user.name", "");
    if ("agentworker".equalsIgnoreCase(me)) {
      return;
    }
    List<String> wrapped = OsSupport.wrapAsWorkerUser(cmd, "agentworker");
    assertTrue(wrapped.get(0).endsWith("runuser") || wrapped.get(0).contains("runuser"));
    assertEquals("-u", wrapped.get(1));
    assertEquals("agentworker", wrapped.get(2));
    assertEquals("-p", wrapped.get(3));
    assertEquals("--", wrapped.get(4));
    assertEquals("agent", wrapped.get(5));
  }

  @Test
  void rejectSamePrincipalAsHelper() {
    String me = System.getProperty("user.name", "user");
    IllegalStateException ex = assertThrows(
        IllegalStateException.class,
        () -> OsSupport.requireDistinctWorkerUser(me));
    assertTrue(ex.getMessage().contains("distinct"));
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void processControllerStoresWorkerOsUser() {
    ProcessController controller = new ProcessController("agent", temp, "agentworker");
    assertEquals("agentworker", controller.workerOsUser());
    IllegalStateException ex = assertThrows(
        IllegalStateException.class,
        () -> controller.start("demo", temp.resolve("work").toString(), null));
    assertTrue(ex.getMessage().toLowerCase().contains("windows"));
  }
}
