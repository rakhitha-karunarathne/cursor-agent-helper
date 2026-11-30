package com.agentrunner.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Compact HS256 JWT helper (no external JWT dependency). */
final class AdminJwt {
  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
  private static final Base64.Decoder B64D = Base64.getUrlDecoder();
  static final long DEFAULT_TTL_SECONDS = 3600; // 1 hour
  static final long MID_TTL_SECONDS = 300; // 5 minutes for password→TOTP mid-auth
  static final String PURPOSE_FULL = "full";
  static final String PURPOSE_MID = "mid";

  private final byte[] secret;

  AdminJwt(byte[] secret) {
    if (secret == null || secret.length < 32) {
      throw new IllegalArgumentException("JWT secret must be at least 32 bytes");
    }
    this.secret = secret.clone();
  }

  String issueFull(String subject, boolean mustChangePassword, boolean mustEnrollTotp, long ttlSeconds) {
    return issue(subject, PURPOSE_FULL, mustChangePassword, mustEnrollTotp, ttlSeconds);
  }

  String issueMid(String subject) {
    return issue(subject, PURPOSE_MID, false, false, MID_TTL_SECONDS);
  }

  /** @deprecated use {@link #issueFull} */
  String issue(String subject, boolean mustChangePassword, boolean mustEnrollTotp, long ttlSeconds) {
    return issueFull(subject, mustChangePassword, mustEnrollTotp, ttlSeconds);
  }

  private String issue(
      String subject,
      String purpose,
      boolean mustChangePassword,
      boolean mustEnrollTotp,
      long ttlSeconds
  ) {
    long now = Instant.now().getEpochSecond();
    ObjectNode header = MAPPER.createObjectNode();
    header.put("alg", "HS256");
    header.put("typ", "JWT");
    ObjectNode payload = MAPPER.createObjectNode();
    payload.put("sub", subject);
    payload.put("purpose", purpose);
    payload.put("iat", now);
    payload.put("exp", now + ttlSeconds);
    payload.put("mustChangePassword", mustChangePassword);
    payload.put("mustEnrollTotp", mustEnrollTotp);
    String signingInput = B64.encodeToString(toBytes(header)) + "." + B64.encodeToString(toBytes(payload));
    return signingInput + "." + B64.encodeToString(hmac(signingInput));
  }

  Optional<Claims> verify(String token) {
    if (token == null || token.isBlank()) {
      return Optional.empty();
    }
    String[] parts = token.split("\\.");
    if (parts.length != 3) {
      return Optional.empty();
    }
    String signingInput = parts[0] + "." + parts[1];
    byte[] expected = hmac(signingInput);
    byte[] actual;
    try {
      actual = B64D.decode(parts[2]);
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
    if (!constantTimeEquals(expected, actual)) {
      return Optional.empty();
    }
    try {
      JsonNode header = MAPPER.readTree(B64D.decode(parts[0]));
      if (!"HS256".equals(header.path("alg").asText())) {
        return Optional.empty();
      }
      JsonNode payload = MAPPER.readTree(B64D.decode(parts[1]));
      long exp = payload.path("exp").asLong(0);
      if (exp < Instant.now().getEpochSecond()) {
        return Optional.empty();
      }
      String sub = payload.path("sub").asText(null);
      if (sub == null || sub.isBlank()) {
        return Optional.empty();
      }
      String purpose = payload.path("purpose").asText(PURPOSE_FULL);
      return Optional.of(new Claims(
          sub,
          purpose,
          payload.path("mustChangePassword").asBoolean(false),
          payload.path("mustEnrollTotp").asBoolean(false),
          exp
      ));
    } catch (Exception e) {
      return Optional.empty();
    }
  }

  private byte[] hmac(String signingInput) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret, "HmacSHA256"));
      return mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("HMAC failed", e);
    }
  }

  private static byte[] toBytes(ObjectNode node) {
    try {
      return MAPPER.writeValueAsBytes(node);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private static boolean constantTimeEquals(byte[] a, byte[] b) {
    if (a.length != b.length) {
      return false;
    }
    int result = 0;
    for (int i = 0; i < a.length; i++) {
      result |= a[i] ^ b[i];
    }
    return result == 0;
  }

  record Claims(String subject, String purpose, boolean mustChangePassword, boolean mustEnrollTotp, long exp) {
    boolean isFull() {
      return PURPOSE_FULL.equals(purpose);
    }

    boolean isMid() {
      return PURPOSE_MID.equals(purpose);
    }

    boolean gatesCleared() {
      // TOTP enroll is optional; only forced password change blocks the console.
      return isFull() && !mustChangePassword;
    }
  }
}
