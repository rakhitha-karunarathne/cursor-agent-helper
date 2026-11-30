package com.agentrunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LogRotatorTest {
  @TempDir Path temp;

  @Test
  void rotatesPerWorkerSubdirAtTenMbAndDeletesOlderThanThirtyDays() throws Exception {
    Path workerLog = Files.createDirectories(temp.resolve("demo"));
    Path active = workerLog.resolve("out.log");
    Files.write(active, new byte[(int) LogRotator.MAX_BYTES]);

    Path stale = workerLog.resolve("out.log.2020-01-01-120000.old.log");
    Files.writeString(stale, "old");
    Files.setLastModifiedTime(stale, FileTime.from(Instant.now().minus(40, ChronoUnit.DAYS)));

    Path fresh = workerLog.resolve("out.log.2099-01-01-120000.old.log");
    Files.writeString(fresh, "keep");
    Files.setLastModifiedTime(fresh, FileTime.from(Instant.now()));

    new LogRotator(temp).maintain();

    assertFalse(Files.exists(active) && Files.size(active) >= LogRotator.MAX_BYTES);
    assertFalse(Files.exists(stale));
    assertTrue(Files.exists(fresh));

    try (Stream<Path> files = Files.list(workerLog)) {
      long rotated = files.filter(p -> p.getFileName().toString().contains(".old.log")).count();
      assertTrue(rotated >= 2);
    }
  }

  @Test
  void stillMaintainsLegacyFlatLogsUnderRoot() throws Exception {
    Path active = temp.resolve("legacy.out.log");
    Files.write(active, new byte[(int) LogRotator.MAX_BYTES]);

    new LogRotator(temp).maintain();

    assertFalse(Files.exists(active) && Files.size(active) >= LogRotator.MAX_BYTES);
    try (Stream<Path> files = Files.list(temp)) {
      assertTrue(files.anyMatch(p -> p.getFileName().toString().contains(".old.log")));
    }
  }

  @Test
  void rotatedNameMatchesRequestedPattern() {
    assertEquals(
        "out.log.2026-11-30-111300.old.log",
        LogRotator.rotatedNameForTest("out.log", LocalDateTime.of(2026, 11, 30, 11, 13, 0))
    );
  }
}
