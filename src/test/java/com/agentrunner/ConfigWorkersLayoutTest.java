package com.agentrunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigWorkersLayoutTest {
  @TempDir Path configDir;

  @Test
  void loadsOnlyWorkersSubdirAndLeavesRootJsonAlone() throws Exception {
    Files.writeString(configDir.resolve("helper-settings.json"), "{\"theme\":\"dark\"}");
    Path workers = ConfigLoader.ensureWorkersDir(configDir);
    Files.writeString(workers.resolve("alpha.json"), """
        {"work_directory":"/w/a","enabled":true}
        """);

    Map<String, ConfigLoader.LoadedConfig> all = new ConfigLoader(workers).loadAll();
    assertEquals(1, all.size());
    assertEquals("/w/a", all.get("alpha").config().workDirectory());
    assertTrue(Files.isRegularFile(configDir.resolve("helper-settings.json")));
  }
}
