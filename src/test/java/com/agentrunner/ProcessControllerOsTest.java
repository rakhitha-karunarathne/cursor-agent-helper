package com.agentrunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class ProcessControllerOsTest {
  @TempDir Path temp;

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void windowsWrapsNonExeAgentWithCmd() {
    ProcessController controller = new ProcessController("agent", temp.resolve("logs"));
    List<String> command = controller.buildCommand("demo", "C:\\work", "C:\\data");
    assertEquals("cmd.exe", command.get(0));
    assertEquals("/c", command.get(1));
    assertEquals("agent", command.get(2));
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void windowsExeAgentSkipsCmdWrapper() {
    ProcessController controller = new ProcessController("agent.exe", temp.resolve("logs"));
    List<String> command = controller.buildCommand("demo", "C:\\work", "C:\\data");
    assertEquals("agent.exe", command.get(0));
    assertFalse(command.contains("cmd.exe"));
  }

  @Test
  @EnabledOnOs({OS.LINUX, OS.MAC})
  void unixRunsAgentDirectlyWithoutCmd() {
    ProcessController controller = new ProcessController("agent", temp.resolve("logs"));
    List<String> command = controller.buildCommand("demo", "/work", "/data");
    assertEquals("agent", command.get(0));
    assertFalse(command.contains("cmd.exe"));
    assertTrue(command.contains("/work"));
    assertTrue(command.contains("/data"));
  }
}
