package com.agentrunner.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AdminHttpServerTest {
  private final HttpClient client = HttpClient.newBuilder()
      .connectTimeout(Duration.ofSeconds(2))
      .build();

  @TempDir Path stateDir;
  @TempDir Path configDir;
  @TempDir Path adminDir;

  @Test
  void getRootServesHtmlShell() throws Exception {
    try (AdminHttpServer server = AdminHttpServer.start(
            "127.0.0.1", 0, stateDir, configDir, FleetService.defaultCheckoutDir(configDir), adminDir)) {
      HttpResponse<String> response = get(server, "/");
      assertEquals(200, response.statusCode());
      assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("text/html"));
      assertTrue(response.body().contains("Agent Helper"));
      assertTrue(response.body().contains("Sign in"));
    }
  }

  @Test
  void getCssServesStylesheet() throws Exception {
    try (AdminHttpServer server = AdminHttpServer.start(
            "127.0.0.1", 0, stateDir, configDir, FleetService.defaultCheckoutDir(configDir), adminDir)) {
      HttpResponse<String> response = get(server, "/app.css");
      assertEquals(200, response.statusCode());
      assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("text/css"));
      assertTrue(response.body().contains("--bg"));
    }
  }

  @Test
  void missingAssetIs404() throws Exception {
    try (AdminHttpServer server = AdminHttpServer.start(
            "127.0.0.1", 0, stateDir, configDir, FleetService.defaultCheckoutDir(configDir), adminDir)) {
      HttpResponse<String> response = get(server, "/no-such-file.js");
      assertEquals(404, response.statusCode());
    }
  }

  @Test
  void pathTraversalIsRejected() throws Exception {
    try (AdminHttpServer server = AdminHttpServer.start(
            "127.0.0.1", 0, stateDir, configDir, FleetService.defaultCheckoutDir(configDir), adminDir)) {
      HttpResponse<String> response = get(server, "/%2e%2e/%2e%2e/pom.xml");
      assertEquals(404, response.statusCode());
      assertNull(AdminHttpServer.resolveClasspathResource("/../../pom.xml"));
    }
  }

  @Test
  void resolveClasspathResourceSandboxes() {
    assertEquals("web/index.html", AdminHttpServer.resolveClasspathResource("/"));
    assertEquals("web/index.html", AdminHttpServer.resolveClasspathResource(""));
    assertEquals("web/app.css", AdminHttpServer.resolveClasspathResource("/app.css"));
    assertNull(AdminHttpServer.resolveClasspathResource("/../secret"));
    assertNull(AdminHttpServer.resolveClasspathResource("/foo/../../etc/passwd"));
    assertNull(AdminHttpServer.resolveClasspathResource("relative"));
  }

  @Test
  void contentTypes() {
    assertTrue(AdminHttpServer.contentTypeFor("web/index.html").startsWith("text/html"));
    assertTrue(AdminHttpServer.contentTypeFor("web/app.css").startsWith("text/css"));
    assertTrue(AdminHttpServer.contentTypeFor("web/app.js").startsWith("text/javascript"));
  }

  private HttpResponse<String> get(AdminHttpServer server, String path) throws Exception {
    HttpRequest request = HttpRequest.newBuilder(URI.create(server.baseUrl().replaceAll("/$", "") + path))
        .timeout(Duration.ofSeconds(2))
        .GET()
        .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }
}
