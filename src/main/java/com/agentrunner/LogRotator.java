package com.agentrunner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Rotates active logs at 10 MB to {@code name.<date>.old.log} and deletes
 * rotated files older than 30 days.
 */
public final class LogRotator {
  private static final Logger LOG = Logger.getLogger(LogRotator.class.getName());
  static final long MAX_BYTES = 10L * 1024 * 1024;
  static final int MAX_AGE_DAYS = 30;
  private static final DateTimeFormatter DATE =
      DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss");

  private final Path logDir;

  public LogRotator(Path logDir) {
    this.logDir = logDir;
  }

  public void maintain() {
    try {
      if (!Files.isDirectory(logDir)) {
        return;
      }
      rotateOversized();
      deleteExpired();
    } catch (IOException e) {
      LOG.log(Level.WARNING, "Log maintenance failed in " + logDir, e);
    }
  }

  public void rotateIfNeeded(Path logFile) {
    try {
      if (Files.isRegularFile(logFile) && Files.size(logFile) >= MAX_BYTES) {
        rotate(logFile);
      }
    } catch (IOException e) {
      LOG.log(Level.WARNING, "Could not rotate " + logFile, e);
    }
  }

  private void rotateOversized() throws IOException {
    try (Stream<Path> files = Files.list(logDir)) {
      for (Path file : files.filter(LogRotator::isActiveLog).toList()) {
        if (Files.size(file) >= MAX_BYTES) {
          rotate(file);
        }
      }
    }
  }

  private void rotate(Path logFile) throws IOException {
    String stamp = LocalDateTime.now().format(DATE);
    Path target = logFile.resolveSibling(logFile.getFileName() + "." + stamp + ".old.log");
    int n = 1;
    while (Files.exists(target)) {
      target = logFile.resolveSibling(logFile.getFileName() + "." + stamp + "-" + n + ".old.log");
      n++;
    }
    final Path rotated = target;
    try {
      Files.move(logFile, rotated);
      LOG.info(() -> "Rotated log " + logFile.getFileName() + " -> " + rotated.getFileName());
    } catch (IOException moveFailed) {
      // File may be locked by a running worker — copy then truncate.
      Files.copy(logFile, rotated, StandardCopyOption.REPLACE_EXISTING);
      Files.writeString(logFile, "");
      LOG.info(() -> "Rotated (copy+truncate) " + logFile.getFileName() + " -> " + rotated.getFileName());
    }
  }

  private void deleteExpired() throws IOException {
    Instant cutoff = Instant.now().minus(MAX_AGE_DAYS, ChronoUnit.DAYS);
    try (Stream<Path> files = Files.list(logDir)) {
      for (Path file : files.filter(LogRotator::isRotatedLog).toList()) {
        FileTime modified = Files.getLastModifiedTime(file);
        if (modified.toInstant().isBefore(cutoff)) {
          Files.deleteIfExists(file);
          LOG.info(() -> "Deleted old log " + file.getFileName());
        }
      }
    }
  }

  static boolean isActiveLog(Path path) {
    String name = path.getFileName().toString();
    return Files.isRegularFile(path)
        && name.endsWith(".log")
        && !name.contains(".old.log");
  }

  static boolean isRotatedLog(Path path) {
    String name = path.getFileName().toString();
    return Files.isRegularFile(path) && name.endsWith(".old.log");
  }

  static String rotatedNameForTest(String fileName, LocalDateTime when) {
    return fileName + "." + when.format(DATE) + ".old.log";
  }
}
