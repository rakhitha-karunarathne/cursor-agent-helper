package com.agentrunner.admin;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** RFC 6238 TOTP (SHA-1, 30s, 6 digits) with Base32 secrets. */
final class Totp {
  private static final char[] BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();
  private static final int STEP_SECONDS = 30;
  private static final int DIGITS = 6;

  private Totp() {}

  static String generateSecret() {
    byte[] raw = new byte[20];
    new SecureRandom().nextBytes(raw);
    return encodeBase32(raw);
  }

  static String otpauthUri(String issuer, String account, String secretBase32) {
    String label = urlEncode(issuer) + ":" + urlEncode(account);
    return "otpauth://totp/" + label
        + "?secret=" + secretBase32.replace("=", "")
        + "&issuer=" + urlEncode(issuer)
        + "&algorithm=SHA1&digits=6&period=30";
  }

  static boolean verify(String secretBase32, String code, long epochSeconds) {
    if (code == null || !code.matches("\\d{6}")) {
      return false;
    }
    long counter = epochSeconds / STEP_SECONDS;
    for (long skew = -1; skew <= 1; skew++) {
      if (generateCode(secretBase32, counter + skew).equals(code)) {
        return true;
      }
    }
    return false;
  }

  static String generateCode(String secretBase32, long counter) {
    byte[] key = decodeBase32(secretBase32);
    byte[] data = ByteBuffer.allocate(8).putLong(counter).array();
    try {
      Mac mac = Mac.getInstance("HmacSHA1");
      mac.init(new SecretKeySpec(key, "HmacSHA1"));
      byte[] hash = mac.doFinal(data);
      int offset = hash[hash.length - 1] & 0x0f;
      int binary = ((hash[offset] & 0x7f) << 24)
          | ((hash[offset + 1] & 0xff) << 16)
          | ((hash[offset + 2] & 0xff) << 8)
          | (hash[offset + 3] & 0xff);
      int otp = binary % 1_000_000;
      return String.format(Locale.ROOT, "%0" + DIGITS + "d", otp);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("TOTP failed", e);
    }
  }

  static String encodeBase32(byte[] data) {
    StringBuilder sb = new StringBuilder((data.length * 8 + 4) / 5);
    int buffer = 0;
    int bitsLeft = 0;
    for (byte b : data) {
      buffer = (buffer << 8) | (b & 0xff);
      bitsLeft += 8;
      while (bitsLeft >= 5) {
        sb.append(BASE32[(buffer >> (bitsLeft - 5)) & 31]);
        bitsLeft -= 5;
      }
    }
    if (bitsLeft > 0) {
      sb.append(BASE32[(buffer << (5 - bitsLeft)) & 31]);
    }
    return sb.toString();
  }

  static byte[] decodeBase32(String encoded) {
    String s = encoded.trim().toUpperCase(Locale.ROOT).replace("=", "").replace(" ", "");
    ByteBuffer out = ByteBuffer.allocate((s.length() * 5) / 8);
    int buffer = 0;
    int bitsLeft = 0;
    for (int i = 0; i < s.length(); i++) {
      int val = indexOfBase32(s.charAt(i));
      if (val < 0) {
        throw new IllegalArgumentException("Invalid Base32");
      }
      buffer = (buffer << 5) | val;
      bitsLeft += 5;
      if (bitsLeft >= 8) {
        out.put((byte) ((buffer >> (bitsLeft - 8)) & 0xff));
        bitsLeft -= 8;
      }
    }
    byte[] result = new byte[out.position()];
    out.flip();
    out.get(result);
    return result;
  }

  private static int indexOfBase32(char c) {
    if (c >= 'A' && c <= 'Z') {
      return c - 'A';
    }
    if (c >= '2' && c <= '7') {
      return 26 + (c - '2');
    }
    return -1;
  }

  private static String urlEncode(String value) {
    return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
  }
}
