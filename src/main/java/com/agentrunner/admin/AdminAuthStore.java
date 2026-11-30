package com.agentrunner.admin;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/** File-backed admin credentials under {@code <adminDir>/admin-auth.json}. */
final class AdminAuthStore {
  private static final Logger LOG = Logger.getLogger(AdminAuthStore.class.getName());
  static final String DEFAULT_USERNAME = "admin";
  static final String DEFAULT_PASSWORD = "admin";
  static final String AUTH_FILE_NAME = "admin-auth.json";

  private static final ObjectMapper MAPPER = new ObjectMapper()
      .enable(SerializationFeature.INDENT_OUTPUT);

  static final int MAX_TOTP_DEVICES = 10;

  private final Path authFile;
  private final Object lock = new Object();
  private AuthDocument doc;
  private AdminJwt jwt;
  /** Pending enroll secrets keyed by username (single-admin; overwritten on restart). */
  private final ConcurrentHashMap<String, PendingEnroll> pendingEnroll = new ConcurrentHashMap<>();

  /** Sibling of {@code config/}: {@code runtime/admin}. */
  static Path defaultAdminDir(Path configDir) {
    Path abs = configDir.toAbsolutePath().normalize();
    Path parent = abs.getParent();
    return parent == null ? abs.resolveSibling("admin") : parent.resolve("admin");
  }

  /** One-shot move from legacy {@code state/admin-auth.json}. */
  static void migrateLegacyAuthFile(Path stateDir, Path adminDir) throws IOException {
    Path legacy = stateDir.resolve(AUTH_FILE_NAME);
    Path target = adminDir.resolve(AUTH_FILE_NAME).toAbsolutePath().normalize();
    if (!Files.isRegularFile(legacy) || Files.exists(target)) {
      return;
    }
    Files.createDirectories(adminDir);
    Files.move(legacy, target);
    LOG.info(() -> "Moved admin auth from " + legacy + " to " + target);
  }

  AdminAuthStore(Path adminDir) throws IOException {
    Objects.requireNonNull(adminDir, "adminDir");
    Files.createDirectories(adminDir);
    this.authFile = adminDir.resolve(AUTH_FILE_NAME).toAbsolutePath().normalize();
    loadOrBootstrap();
  }

  Path authFile() {
    return authFile;
  }

  AdminJwt jwt() {
    return jwt;
  }

  String username() {
    synchronized (lock) {
      return doc.username;
    }
  }

  boolean mustChangePassword() {
    synchronized (lock) {
      return doc.mustChangePassword;
    }
  }

  boolean mustEnrollTotp() {
    synchronized (lock) {
      return doc.totpDevices == null || doc.totpDevices.isEmpty();
    }
  }

  int totpDeviceCount() {
    synchronized (lock) {
      return doc.totpDevices == null ? 0 : doc.totpDevices.size();
    }
  }

  boolean verifyPassword(String username, char[] password) {
    synchronized (lock) {
      if (!doc.username.equals(username)) {
        // Still run a hash to reduce timing oracle on username.
        PasswordHasher.verify(password, doc.passwordSalt, doc.passwordHash, doc.pbkdf2Iterations);
        return false;
      }
      return PasswordHasher.verify(password, doc.passwordSalt, doc.passwordHash, doc.pbkdf2Iterations);
    }
  }

  void changePassword(char[] newPassword) throws IOException {
    if (newPassword == null || newPassword.length < 8) {
      throw new IllegalArgumentException("Password must be at least 8 characters.");
    }
    synchronized (lock) {
      PasswordHasher.HashedPassword hashed = PasswordHasher.hash(newPassword);
      doc.passwordSalt = hashed.saltB64();
      doc.passwordHash = hashed.hashB64();
      doc.pbkdf2Iterations = hashed.iterations();
      doc.mustChangePassword = false;
      saveLocked();
    }
  }

  boolean verifyAnyTotp(String code) {
    synchronized (lock) {
      if (doc.totpDevices == null || doc.totpDevices.isEmpty()) {
        return false;
      }
      long now = Instant.now().getEpochSecond();
      for (TotpDevice device : doc.totpDevices) {
        if (device.secret != null && Totp.verify(device.secret, code, now)) {
          return true;
        }
      }
      return false;
    }
  }

  /** Public device rows — never includes secrets. */
  List<TotpDeviceView> listDevices() {
    synchronized (lock) {
      List<TotpDeviceView> out = new ArrayList<>();
      if (doc.totpDevices == null) {
        return out;
      }
      for (TotpDevice device : doc.totpDevices) {
        out.add(new TotpDeviceView(device.id, device.label, device.createdAt));
      }
      return out;
    }
  }

  PendingEnroll beginEnroll(String label) {
    synchronized (lock) {
      if (doc.totpDevices != null && doc.totpDevices.size() >= MAX_TOTP_DEVICES) {
        throw new IllegalStateException("Authenticator device limit reached.");
      }
    }
    String name = (label == null || label.isBlank()) ? "Primary" : label.trim();
    String secret = Totp.generateSecret();
    PendingEnroll pending = new PendingEnroll(name, secret, Instant.now().getEpochSecond());
    pendingEnroll.put(username(), pending);
    return pending;
  }

  TotpDevice confirmEnroll(String code) throws IOException {
    synchronized (lock) {
      PendingEnroll pending = pendingEnroll.get(username());
      if (pending == null) {
        throw new IllegalStateException("No pending authenticator enrollment.");
      }
      if (!Totp.verify(pending.secret(), code, Instant.now().getEpochSecond())) {
        throw new IllegalArgumentException("That code didn’t work. Try again.");
      }
      if (doc.totpDevices == null) {
        doc.totpDevices = new ArrayList<>();
      }
      if (doc.totpDevices.size() >= MAX_TOTP_DEVICES) {
        pendingEnroll.remove(username());
        throw new IllegalStateException("Authenticator device limit reached.");
      }
      TotpDevice device = new TotpDevice();
      device.id = UUID.randomUUID().toString();
      device.label = pending.label();
      device.secret = pending.secret();
      device.createdAt = Instant.now().toString();
      doc.totpDevices.add(device);
      saveLocked();
      pendingEnroll.remove(username());
      return device;
    }
  }

  void removeDevice(String id) throws IOException {
    if (id == null || id.isBlank()) {
      throw new IllegalArgumentException("Device id required.");
    }
    synchronized (lock) {
      if (doc.totpDevices == null || doc.totpDevices.isEmpty()) {
        throw new IllegalArgumentException("Device not found.");
      }
      if (doc.totpDevices.size() <= 1) {
        throw new IllegalStateException("Add another device before removing this one.");
      }
      boolean removed = doc.totpDevices.removeIf(d -> id.equals(d.id));
      if (!removed) {
        throw new IllegalArgumentException("Device not found.");
      }
      saveLocked();
    }
  }

  String otpauthUri(PendingEnroll pending) {
    return Totp.otpauthUri("Agent Helper", username(), pending.secret());
  }

  private void loadOrBootstrap() throws IOException {
    synchronized (lock) {
      if (Files.isRegularFile(authFile)) {
        doc = MAPPER.readValue(authFile.toFile(), AuthDocument.class);
        validateLoaded(doc);
        jwt = new AdminJwt(Base64Url.decode(doc.jwtSecret));
        LOG.info(() -> "Loaded admin auth from " + authFile);
        return;
      }
      PasswordHasher.HashedPassword hashed = PasswordHasher.hash(DEFAULT_PASSWORD.toCharArray());
      byte[] secret = new byte[32];
      new SecureRandom().nextBytes(secret);
      doc = new AuthDocument();
      doc.username = DEFAULT_USERNAME;
      doc.passwordSalt = hashed.saltB64();
      doc.passwordHash = hashed.hashB64();
      doc.pbkdf2Iterations = hashed.iterations();
      doc.mustChangePassword = true;
      doc.jwtSecret = Base64Url.encode(secret);
      doc.totpDevices = new ArrayList<>();
      saveLocked();
      jwt = new AdminJwt(secret);
      LOG.warning(() -> "Bootstrapped default admin credentials at " + authFile
          + " (username=" + DEFAULT_USERNAME + ", mustChangePassword=true;"
          + " change the default password on first login)");
    }
  }

  private void saveLocked() throws IOException {
    Path tmp = authFile.resolveSibling(AUTH_FILE_NAME + ".tmp");
    MAPPER.writeValue(tmp.toFile(), doc);
    try {
      Files.move(tmp, authFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
          java.nio.file.StandardCopyOption.ATOMIC_MOVE);
    } catch (java.nio.file.AtomicMoveNotSupportedException e) {
      Files.move(tmp, authFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
    restrictOwnerOnly(authFile);
  }

  private static void restrictOwnerOnly(Path file) {
    try {
      Set<PosixFilePermission> perms = EnumSet.of(
          PosixFilePermission.OWNER_READ,
          PosixFilePermission.OWNER_WRITE
      );
      Files.setPosixFilePermissions(file, perms);
    } catch (UnsupportedOperationException | IOException ignored) {
      // Windows / non-POSIX: best-effort only.
    }
  }

  private static void validateLoaded(AuthDocument doc) {
    if (doc.username == null || doc.username.isBlank()
        || doc.passwordHash == null || doc.passwordSalt == null
        || doc.jwtSecret == null || doc.jwtSecret.isBlank()) {
      throw new IllegalStateException("admin-auth.json is incomplete");
    }
    if (doc.pbkdf2Iterations <= 0 || doc.pbkdf2Iterations > 500_000) {
      doc.pbkdf2Iterations = 120_000;
    }
    if (doc.totpDevices == null) {
      doc.totpDevices = new ArrayList<>();
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static final class AuthDocument {
    public String username;
    public String passwordSalt;
    public String passwordHash;
    public int pbkdf2Iterations = 120_000;
    public boolean mustChangePassword;
    public String jwtSecret;
    public List<TotpDevice> totpDevices = new ArrayList<>();
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static final class TotpDevice {
    public String id;
    public String label;
    public String secret;
    public String createdAt;
  }

  /** Device metadata for APIs — no secret. */
  record TotpDeviceView(String id, String label, String createdAt) {}

  record PendingEnroll(String label, String secret, long createdEpochSeconds) {}

  /** URL-safe Base64 without padding for secrets. */
  static final class Base64Url {
    private static final java.util.Base64.Encoder ENC = java.util.Base64.getUrlEncoder().withoutPadding();
    private static final java.util.Base64.Decoder DEC = java.util.Base64.getUrlDecoder();

    private Base64Url() {}

    static String encode(byte[] bytes) {
      return ENC.encodeToString(bytes);
    }

    static byte[] decode(String text) {
      return DEC.decode(text);
    }
  }
}
