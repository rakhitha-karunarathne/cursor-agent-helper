package com.agentrunner;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record WorkerConfig(
    @JsonProperty("work_directory") String workDirectory,
    boolean enabled,
    @JsonProperty("api_key") String apiKey
) {
  public WorkerConfig {
    if (workDirectory == null || workDirectory.isBlank()) {
      throw new IllegalArgumentException("work_directory is required");
    }
    workDirectory = workDirectory.trim();
    if (apiKey != null) {
      apiKey = apiKey.isBlank() ? null : apiKey.trim();
    }
  }

  /** Key used only to detect auth config changes — never the secret itself. */
  public String apiKeyFingerprint() {
    String resolved = ApiKeyResolver.resolve(apiKey);
    if (resolved == null) {
      return "none";
    }
    if (apiKey != null) {
      return "config:" + Integer.toHexString(resolved.hashCode());
    }
    return "env:" + Integer.toHexString(resolved.hashCode());
  }
}
