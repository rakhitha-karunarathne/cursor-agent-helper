package com.agentrunner;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WorkerConfigTest {
  @Test
  void absentConnectWorkspaceIsFalse() throws Exception {
    WorkerConfig config = Json.MAPPER.readValue("""
        {
          "work_directory": "/tmp/repo",
          "enabled": true
        }
        """, WorkerConfig.class);
    assertFalse(config.connectWorkspace());
  }

  @Test
  void nullConnectWorkspaceIsFalse() throws Exception {
    WorkerConfig config = Json.MAPPER.readValue("""
        {
          "work_directory": "/tmp/repo",
          "enabled": true,
          "connect_workspace": null
        }
        """, WorkerConfig.class);
    assertFalse(config.connectWorkspace());
  }

  @Test
  void trueConnectWorkspaceIsTrue() throws Exception {
    WorkerConfig config = Json.MAPPER.readValue("""
        {
          "work_directory": "/tmp/repo",
          "enabled": true,
          "connect_workspace": true
        }
        """, WorkerConfig.class);
    assertTrue(config.connectWorkspace());
  }
}
