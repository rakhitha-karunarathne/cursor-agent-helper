package com.agentrunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ApiKeyResolverTest {
  @Test
  void prefersConfigThenHelperThenCursorEnv() {
    Map<String, String> env = Map.of(
        ApiKeyResolver.HELPER_ENV, "helper-key",
        ApiKeyResolver.CURSOR_ENV, "cursor-key"
    );
    assertEquals("from-config", ApiKeyResolver.resolve("from-config", env));
    assertEquals("helper-key", ApiKeyResolver.resolve(null, env));
    assertEquals("helper-key", ApiKeyResolver.resolve("  ", env));
    assertEquals(
        "cursor-key",
        ApiKeyResolver.resolve(null, Map.of(ApiKeyResolver.CURSOR_ENV, "cursor-key"))
    );
    assertNull(ApiKeyResolver.resolve(null, Map.of()));
  }
}
