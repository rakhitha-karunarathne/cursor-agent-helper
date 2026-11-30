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
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Rotates active logs at 10 MB to {@code name.<date>.old.log} and deletes
 * rotated files older than 30 days. Walks {@code state/<worker>/} homes and
 * legacy {@code state/log/} layouts.
 */
public final class LogRotator {
  private static final Logger LOG = Logger.getLogger(LogRotator.class.getName());
  static final long MAX_BYTES = 10L * 1024 * 1024;
  static final int MAX_AGE_DAYS = 30;
  private static final DateTimeFormatter DATE =
      DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss");

  private final Path stateDir;

  public LogRotator(Path stateDir) {
    this.stateDir = stateDir;
  }

  public void maintain() {
    try {
      if (!Files.isDirectory(stateDir)) {
        return;
      }
      rotateOversized();
      deleteExpired();
    } catch (IOException e) {
      LOG.log(Level.WARNING, "Log maintenance failed in " + stateDir, e);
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
    for (Path file : listActiveLogs()) {
      if (Files.size(file) >= MAX_BYTES) {
        rotate(file);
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
      Files.copy(logFile, rotated, StandardCopyOption.REPLACE_EXISTING);
      Files.writeString(logFile, "");
      LOG.info(() -> "Rotated (copy+truncate) " + logFile.getFileName() + " -> " + rotated.getFileName());
    }
  }

  private void deleteExpired() throws IOException {
    Instant cutoff = Instant.now().minus(MAX_AGE_DAYS, ChronoUnit.DAYS);
    for (Path file : listRotatedLogs()) {
      FileTime modified = Files.getLastModifiedTime(file);
      if (modified.toInstant().isBefore(cutoff)) {
        Files.deleteIfExists(file);
        LOG.info(() -> "Deleted old log " + file.getFileName());
      }
    }
  }

  private List<Path> listActiveLogs() throws IOException {
    return listLogs(true);
  }

  private List<Path> listRotatedLogs() throws IOException {
    return listLogs(false);
  }

  private List<Path> listLogs(boolean active) throws IOException {
    List<Path> found = new ArrayList<>();
    try (Stream<Path> entries = Files.list(stateDir)) {
      for (Path entry : entries.toList()) {
        String name = entry.getFileName().toString();
        if (Files.isDirectory(entry)) {
          if (name.equals("data")) {
            continue;
          }
          if (name.equals("log")) {
            collectFromLegacyLogRoot(entry, active, found);
            continue;
          }
          collectFromDir(entry, active, found);
        } else if (active ? isActiveLog(entry) : isRotatedLog(entry)) {
          found.add(entry);
        }
      }
    }
    return found;
  }

  private static void collectFromLegacyLogRoot(Path logRoot, boolean active, List<Path> found)
      throws IOException {
    try (Stream<Path> entries = Files.list(logRoot)) {
      for (Path entry : entries.toList()) {
        if (Files.isDirectory(entry)) {
          collectFromDir(entry, active, found);
        } else if (active ? isActiveLog(entry) : isRotatedLog(entry)) {
          found.add(entry);
        }
      }
    }
  }

  private static void collectFromDir(Path dir, boolean active, List<Path> found) throws IOException {
    try (Stream<Path> nested = Files.list(dir)) {
      nested.filter(active ? LogRotator::isActiveLog : LogRotator::isRotatedLog).forEach(found::add);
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
