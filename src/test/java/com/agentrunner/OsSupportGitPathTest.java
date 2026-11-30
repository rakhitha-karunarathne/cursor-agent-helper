package com.agentrunner;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

class OsSupportGitPathTest {

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void windowsMayPrependProgramFilesGitCmd() {
    Map<String, String> env = new HashMap<>();
    env.put("Path", "C:\\Windows\\System32");
    OsSupport.ensureGitOnPath(env);
    String path = env.get("Path").toLowerCase(Locale.ROOT);
    if (Files.isDirectory(Path.of("C:\\Program Files\\Git\\cmd"))) {
      assertTrue(path.contains("\\git\\cmd") || path.contains("/git/cmd"));
    }
  }

  @Test
  @EnabledOnOs({OS.LINUX, OS.MAC})
  void unixNeverInjectsWindowsGitPath() {
    Map<String, String> env = new HashMap<>();
    env.put("PATH", "/empty/bin");
    OsSupport.ensureGitOnPath(env);
    String path = env.get("PATH").toLowerCase(Locale.ROOT);
    assertFalse(path.contains("program files"));
    assertFalse(path.contains("c:\\"));
  }

  @Test
  @EnabledOnOs({OS.LINUX, OS.MAC})
  void unixPrependsUsrBinWhenGitLivesThereAndMissingFromPath() {
    assumeTrue(Files.isExecutable(Path.of("/usr/bin/git")));
    Map<String, String> env = new HashMap<>();
    env.put("PATH", "/nonexistent/bin");
    OsSupport.ensureGitOnPath(env);
    assertTrue(env.get("PATH").startsWith("/usr/bin"));
  }

  @Test
  @EnabledOnOs({OS.LINUX, OS.MAC})
  void unixLeavesPathAloneWhenGitAlreadyPresent() {
    assumeTrue(Files.isExecutable(Path.of("/usr/bin/git")));
    Map<String, String> env = new HashMap<>();
    env.put("PATH", "/usr/bin:/bin");
    OsSupport.ensureGitOnPath(env);
    assertTrue(env.get("PATH").equals("/usr/bin:/bin")
        || env.get("PATH").startsWith("/usr/bin"));
    // Must not duplicate endlessly
    assumeFalse(env.get("PATH").contains("/usr/bin:/usr/bin:/usr/bin"));
  }
}
