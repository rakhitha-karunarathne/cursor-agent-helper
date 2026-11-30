package com.agentrunner;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record WorkerRuntime(
    String name,
    @JsonProperty("work_directory") String workDirectory,
    boolean enabled,
    long pid,
    @JsonProperty("started_at") Instant startedAt,
    String status,
    @JsonProperty("config_file") String configFile,
    @JsonProperty("command_line") String commandLine,
    @JsonProperty("api_key_source") String apiKeySource,
    @JsonProperty("connect_workspace") boolean connectWorkspace
) {
  public static WorkerRuntime running(
      String name,
      String workDirectory,
      long pid,
      String configFile,
      String commandLine,
      String apiKeySource,
      boolean connectWorkspace
  ) {
    return new WorkerRuntime(
        name,
        workDirectory,
        true,
        pid,
        Instant.now(),
        "running",
        configFile,
        commandLine,
        apiKeySource,
        connectWorkspace
    );
  }
}
