package com.agentrunner.admin;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class PasswordHasher {
  private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
  private static final int ITERATIONS = 120_000;
  private static final int KEY_LENGTH_BITS = 256;
  private static final int SALT_BYTES = 16;

  private PasswordHasher() {}

  static HashedPassword hash(char[] password) {
    byte[] salt = new byte[SALT_BYTES];
    new SecureRandom().nextBytes(salt);
    byte[] hash = pbkdf2(password, salt);
    return new HashedPassword(
        Base64.getEncoder().encodeToString(salt),
        Base64.getEncoder().encodeToString(hash),
        ITERATIONS
    );
  }

  static boolean verify(char[] password, String saltB64, String hashB64, int iterations) {
    byte[] salt = Base64.getDecoder().decode(saltB64);
    byte[] expected = Base64.getDecoder().decode(hashB64);
    byte[] actual = pbkdf2(password, salt, iterations);
    return constantTimeEquals(expected, actual);
  }

  private static byte[] pbkdf2(char[] password, byte[] salt) {
    return pbkdf2(password, salt, ITERATIONS);
  }

  private static byte[] pbkdf2(char[] password, byte[] salt, int iterations) {
    try {
      PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, KEY_LENGTH_BITS);
      return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("PBKDF2 failed", e);
    }
  }

  private static boolean constantTimeEquals(byte[] a, byte[] b) {
    if (a == null || b == null || a.length != b.length) {
      return false;
    }
    int result = 0;
    for (int i = 0; i < a.length; i++) {
      result |= a[i] ^ b[i];
    }
    return result == 0;
  }

  record HashedPassword(String saltB64, String hashB64, int iterations) {
    @Override
    public String toString() {
      return "HashedPassword[iterations=" + iterations + "]";
    }

    @Override
    public boolean equals(Object o) {
      if (this == o) {
        return true;
      }
      if (!(o instanceof HashedPassword other)) {
        return false;
      }
      return iterations == other.iterations
          && saltB64.equals(other.saltB64)
          && hashB64.equals(other.hashB64);
    }

    @Override
    public int hashCode() {
      return Arrays.hashCode(new Object[] {saltB64, hashB64, iterations});
    }
  }
}
