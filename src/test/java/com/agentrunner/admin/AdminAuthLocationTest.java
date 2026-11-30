package com.agentrunner.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AdminAuthLocationTest {
  @TempDir Path runtime;

  @Test
  void defaultAdminDirIsSiblingOfConfig() {
    Path config = runtime.resolve("config");
    assertEquals(runtime.resolve("admin"), AdminAuthStore.defaultAdminDir(config));
  }

  @Test
  void migrateMovesLegacyStateAuthOnce() throws Exception {
    Path state = Files.createDirectories(runtime.resolve("state"));
    Path admin = runtime.resolve("admin");
    Path legacy = state.resolve(AdminAuthStore.AUTH_FILE_NAME);
    Files.writeString(legacy, "{\"username\":\"admin\"}");

    AdminAuthStore.migrateLegacyAuthFile(state, admin);

    Path target = admin.resolve(AdminAuthStore.AUTH_FILE_NAME);
    assertTrue(Files.isRegularFile(target));
    assertFalse(Files.exists(legacy));
    assertEquals("{\"username\":\"admin\"}", Files.readString(target));

    Files.writeString(legacy, "should-not-overwrite");
    AdminAuthStore.migrateLegacyAuthFile(state, admin);
    assertEquals("{\"username\":\"admin\"}", Files.readString(target));
  }
}
