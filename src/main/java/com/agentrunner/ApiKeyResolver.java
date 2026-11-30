package com.agentrunner;

/**
 * Resolves the Cursor API key for a worker:
 * config api_key → CURSOR_AGENT_HELPER_API_KEY → CURSOR_API_KEY.
 */
public final class ApiKeyResolver {
  public static final String HELPER_ENV = "CURSOR_AGENT_HELPER_API_KEY";
  public static final String CURSOR_ENV = "CURSOR_API_KEY";

  private ApiKeyResolver() {}

  public static String resolve(String configApiKey) {
    return resolve(configApiKey, System.getenv());
  }

  static String resolve(String configApiKey, java.util.Map<String, String> env) {
    if (configApiKey != null && !configApiKey.isBlank()) {
      return configApiKey.trim();
    }
    String helper = env.get(HELPER_ENV);
    if (helper != null && !helper.isBlank()) {
      return helper.trim();
    }
    String cursor = env.get(CURSOR_ENV);
    if (cursor != null && !cursor.isBlank()) {
      return cursor.trim();
    }
    return null;
  }
}
