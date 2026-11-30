package com.agentrunner.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.agentrunner.ConfigLoader;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FleetAgentsApiTest {
  private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
  private final ObjectMapper mapper = new ObjectMapper();

  @TempDir Path stateDir;
  @TempDir Path configDir;
  @TempDir Path checkoutDir;
  @TempDir Path adminDir;
  @TempDir Path gitFixtureRoot;

  private Path workerJson(String fileName) throws Exception {
    Path workers = ConfigLoader.workersDir(configDir);
    Files.createDirectories(workers);
    return workers.resolve(fileName);
  }

  @Test
  void agentsRequireJwt() throws Exception {
    try (AdminHttpServer server = AdminHttpServer.start("127.0.0.1", 0, stateDir, configDir, checkoutDir, adminDir)) {
      assertEquals(401, get(server, "/api/agents", null).statusCode());
      assertEquals(401, patch(server, "/api/agents/demo", "{\"enabled\":false}", null).statusCode());
      assertEquals(401, delete(server, "/api/agents/demo?deleteCheckout=false", null).statusCode());
      assertEquals(401, post(server, "/api/agents",
          "{\"name\":\"x\",\"gitUrl\":\"https://example.com/r.git\"}", null).statusCode());
      assertEquals(401, get(server, "/api/agents/demo/logs", null).statusCode());
    }
  }

  @Test
  void listShapeHasApiKeyBoolNeverExposesKeyAndPatchEnabled() throws Exception {
    Files.writeString(workerJson("alpha.json"), """
        {
          "work_directory": "D:/work/alpha",
          "enabled": true,
          "api_key": "secret-should-not-leak"
        }
        """);
    Files.writeString(workerJson("beta.json"), """
        {
          "work_directory": "D:/work/beta",
          "enabled": false
        }
        """);
    // Running join via state home worker.json
    Path workerHome = stateDir.resolve("alpha");
    Files.createDirectories(workerHome);
    Files.writeString(workerHome.resolve("worker.json"), """
        {
          "name": "alpha",
          "work_directory": "D:/work/alpha",
          "enabled": true,
          "pid": 4242,
          "started_at": "2026-01-01T00:00:00Z",
          "status": "running",
          "config_file": "alpha.json",
          "command_line": "agent",
          "api_key_source": "config"
        }
        """);

    String token = bootstrapClearedSession("password123");

    try (AdminHttpServer server = AdminHttpServer.start("127.0.0.1", 0, stateDir, configDir, checkoutDir, adminDir)) {
      HttpResponse<String> list = get(server, "/api/agents", token);
      assertEquals(200, list.statusCode());
      JsonNode body = mapper.readTree(list.body());
      assertTrue(body.has("agents"));
      assertEquals(2, body.path("agents").size());

      JsonNode alpha = findByName(body.path("agents"), "alpha");
      JsonNode beta = findByName(body.path("agents"), "beta");
      assertEquals("D:/work/alpha", alpha.path("workDirectory").asText());
      assertTrue(alpha.path("enabled").asBoolean());
      assertTrue(alpha.path("running").asBoolean());
      assertTrue(alpha.path("hasApiKey").isBoolean());
      assertTrue(alpha.path("hasApiKey").asBoolean());
      assertTrue(alpha.has("connectWorkspace"));
      assertFalse(alpha.path("connectWorkspace").asBoolean());
      assertFalse(alpha.has("api_key"));
      assertFalse(alpha.has("apiKey"));
      assertFalse(list.body().contains("secret-should-not-leak"));

      assertFalse(beta.path("enabled").asBoolean());
      assertFalse(beta.path("running").asBoolean());
      assertFalse(beta.path("hasApiKey").asBoolean());
      assertFalse(beta.path("connectWorkspace").asBoolean());

      HttpResponse<String> patched = patch(server, "/api/agents/alpha", "{\"enabled\":false}", token);
      assertEquals(200, patched.statusCode());
      JsonNode patchBody = mapper.readTree(patched.body());
      assertEquals("alpha", patchBody.path("name").asText());
      assertFalse(patchBody.path("enabled").asBoolean());
      assertTrue(patchBody.path("hasApiKey").asBoolean());
      assertFalse(patched.body().contains("secret-should-not-leak"));

      String onDisk = Files.readString(workerJson("alpha.json"));
      assertTrue(onDisk.contains("\"enabled\" : false") || onDisk.contains("\"enabled\": false")
          || onDisk.contains("\"enabled\":false"));
      assertTrue(onDisk.contains("secret-should-not-leak"));

      // Path isolation: only the test configDir is scanned (no leakage from other dirs).
      assertEquals(2, mapper.readTree(get(server, "/api/agents", token).body()).path("agents").size());
    }
  }

  @Test
  void createAgentClonesWritesConfigNeverEchoesApiKey() throws Exception {
    Path remote = initLocalGitRepo(gitFixtureRoot.resolve("remote-src"));
    String token = bootstrapClearedSession("password123");
    String gitUrl = remote.toAbsolutePath().toString().replace('\\', '/');

    try (AdminHttpServer server = AdminHttpServer.start("127.0.0.1", 0, stateDir, configDir, checkoutDir, adminDir)) {
      String bodyJson = mapper.createObjectNode()
          .put("name", "acme-api")
          .put("gitUrl", gitUrl)
          .put("enabled", true)
          .put("connectWorkspace", true)
          .put("apiKey", "secret-create-key")
          .toString();
      HttpResponse<String> created = post(server, "/api/agents", bodyJson, token);
      assertEquals(201, created.statusCode(), created.body());
      JsonNode body = mapper.readTree(created.body());
      assertEquals("acme-api", body.path("name").asText());
      assertTrue(body.path("enabled").asBoolean());
      assertTrue(body.path("connectWorkspace").asBoolean());
      assertTrue(body.path("workDirectory").asText().replace('\\', '/')
          .endsWith("/checkout/acme-api")
          || body.path("workDirectory").asText().replace('\\', '/').endsWith("/acme-api"));
      assertFalse(body.has("apiKey"));
      assertFalse(body.has("api_key"));
      assertFalse(created.body().contains("secret-create-key"));

      Path checkout = checkoutDir.resolve("acme-api");
      assertTrue(Files.isDirectory(checkout.resolve(".git")) || Files.isDirectory(checkout));
      assertTrue(Files.isRegularFile(checkout.resolve("README.md")));

      String onDisk = Files.readString(workerJson("acme-api.json"));
      assertTrue(onDisk.contains("secret-create-key"));
      assertTrue(onDisk.contains("\"enabled\"") && onDisk.contains("true"));
      assertTrue(onDisk.contains("connect_workspace") && onDisk.contains("true"));
    }
  }

  @Test
  void patchAllowsFieldsRefusesRenameEmptyApiKeyUnchanged() throws Exception {
    Files.writeString(workerJson("gamma.json"), """
        {
          "work_directory": "D:/work/gamma",
          "enabled": true,
          "api_key": "keep-me-secret"
        }
        """);
    String token = bootstrapClearedSession("password123");

    try (AdminHttpServer server = AdminHttpServer.start("127.0.0.1", 0, stateDir, configDir, checkoutDir, adminDir)) {
      String patchJson = mapper.createObjectNode()
          .put("enabled", false)
          .put("workDirectory", "D:/work/gamma-moved")
          .put("connectWorkspace", true)
          .put("apiKey", "")
          .toString();
      HttpResponse<String> patched = patch(server, "/api/agents/gamma", patchJson, token);
      assertEquals(200, patched.statusCode(), patched.body());
      JsonNode body = mapper.readTree(patched.body());
      assertEquals("gamma", body.path("name").asText());
      assertEquals("D:/work/gamma-moved", body.path("workDirectory").asText());
      assertFalse(body.path("enabled").asBoolean());
      assertTrue(body.path("connectWorkspace").asBoolean());
      assertTrue(body.path("hasApiKey").asBoolean());
      assertFalse(body.has("apiKey"));
      assertFalse(body.has("api_key"));
      assertFalse(patched.body().contains("keep-me-secret"));

      String onDisk = Files.readString(workerJson("gamma.json"));
      assertTrue(onDisk.contains("keep-me-secret"));
      assertTrue(onDisk.contains("gamma-moved"));
      assertTrue(onDisk.contains("connect_workspace") && onDisk.contains("true"));

      String snake = mapper.createObjectNode()
          .put("work_directory", "D:/work/gamma-snake")
          .put("api_key", "new-secret-key")
          .toString();
      HttpResponse<String> snakePatched = patch(server, "/api/agents/gamma", snake, token);
      assertEquals(200, snakePatched.statusCode(), snakePatched.body());
      JsonNode snakeBody = mapper.readTree(snakePatched.body());
      assertEquals("D:/work/gamma-snake", snakeBody.path("workDirectory").asText());
      assertTrue(snakeBody.path("hasApiKey").asBoolean());
      assertFalse(snakePatched.body().contains("new-secret-key"));
      assertFalse(snakePatched.body().contains("keep-me-secret"));
      String afterKey = Files.readString(workerJson("gamma.json"));
      assertTrue(afterKey.contains("new-secret-key"));
      assertFalse(afterKey.contains("keep-me-secret"));

      HttpResponse<String> rename = patch(server, "/api/agents/gamma",
          "{\"name\":\"renamed\",\"enabled\":true}", token);
      assertEquals(400, rename.statusCode(), rename.body());
      assertTrue(rename.body().toLowerCase().contains("rename"));

      HttpResponse<String> unknown = patch(server, "/api/agents/gamma",
          "{\"gitUrl\":\"https://example.com/x.git\"}", token);
      assertEquals(400, unknown.statusCode(), unknown.body());
      assertTrue(unknown.body().toLowerCase().contains("unknown")
          || unknown.body().toLowerCase().contains("unsupported"));
    }
  }

  @Test
  void deleteRemovesConfigSandboxRefusesOutsideCheckout() throws Exception {
    Path inside = checkoutDir.resolve("boxed");
    Files.createDirectories(inside);
    Files.writeString(inside.resolve("marker.txt"), "keep-or-delete\n");
    Files.writeString(workerJson("boxed.json"), """
        {
          "work_directory": "%s",
          "enabled": true,
          "api_key": "boxed-secret"
        }
        """.formatted(inside.toAbsolutePath().toString().replace('\\', '/')));

    Path outside = gitFixtureRoot.resolve("outside-work");
    Files.createDirectories(outside);
    Files.writeString(outside.resolve("stay.txt"), "must-remain\n");
    Files.writeString(workerJson("loose.json"), """
        {
          "work_directory": "%s",
          "enabled": true
        }
        """.formatted(outside.toAbsolutePath().toString().replace('\\', '/')));

    String token = bootstrapClearedSession("password123");

    try (AdminHttpServer server = AdminHttpServer.start("127.0.0.1", 0, stateDir, configDir, checkoutDir, adminDir)) {
      HttpResponse<String> refuse = delete(server, "/api/agents/loose?deleteCheckout=true", token);
      assertEquals(400, refuse.statusCode(), refuse.body());
      assertTrue(refuse.body().toLowerCase().contains("checkout")
          || refuse.body().toLowerCase().contains("refuse"));
      assertTrue(Files.isRegularFile(workerJson("loose.json")));
      assertTrue(Files.isRegularFile(outside.resolve("stay.txt")));

      HttpResponse<String> dropLoose = delete(server, "/api/agents/loose?deleteCheckout=false", token);
      assertEquals(200, dropLoose.statusCode(), dropLoose.body());
      JsonNode looseBody = mapper.readTree(dropLoose.body());
      assertEquals("loose", looseBody.path("name").asText());
      assertTrue(looseBody.path("configRemoved").asBoolean());
      assertFalse(looseBody.path("checkoutDeleted").asBoolean());
      assertFalse(Files.exists(workerJson("loose.json")));
      assertTrue(Files.isRegularFile(outside.resolve("stay.txt")));

      HttpResponse<String> dropBoxed = delete(server, "/api/agents/boxed?deleteCheckout=true", token);
      assertEquals(200, dropBoxed.statusCode(), dropBoxed.body());
      JsonNode boxedBody = mapper.readTree(dropBoxed.body());
      assertTrue(boxedBody.path("configRemoved").asBoolean());
      assertTrue(boxedBody.path("checkoutDeleted").asBoolean());
      assertFalse(boxedBody.has("apiKey"));
      assertFalse(dropBoxed.body().contains("boxed-secret"));
      assertFalse(Files.exists(workerJson("boxed.json")));
      assertFalse(Files.exists(inside));
    }
  }

  @Test
  void logsRejectSandboxEscapeAndServeOutErrWithTailCap() throws Exception {
    Path home = stateDir.resolve("alpha");
    Files.createDirectories(home);
    Files.writeString(home.resolve("err.log"), "err-only-1\nerr-only-2\n");
    // Sibling worker content must never appear when reading alpha.
    Path sibling = stateDir.resolve("beta");
    Files.createDirectories(sibling);
    Files.writeString(sibling.resolve("out.log"), "SECRET-SIBLING\n");

    StringBuilder many = new StringBuilder();
    for (int i = 1; i <= FleetService.MAX_LOG_TAIL + 50; i++) {
      many.append("L").append(i).append('\n');
    }
    Files.writeString(home.resolve("out.log"), many.toString());

    String token = bootstrapClearedSession("password123");

    try (AdminHttpServer server = AdminHttpServer.start("127.0.0.1", 0, stateDir, configDir, checkoutDir, adminDir)) {
      // Path tricks / ".." home escape ? 400 (never read outside state/<sanitized-name>/).
      HttpResponse<String> nameDotDot = get(server, "/api/agents/../logs?stream=out", token);
      assertEquals(400, nameDotDot.statusCode(), nameDotDot.body());
      assertTrue(nameDotDot.body().toLowerCase().contains("escape")
          || nameDotDot.body().toLowerCase().contains("invalid"), nameDotDot.body());

      HttpResponse<String> nestedEscape = get(server, "/api/agents/../beta/logs?stream=out", token);
      assertTrue(nestedEscape.statusCode() == 400 || nestedEscape.statusCode() == 404,
          nestedEscape.body());

      HttpResponse<String> badStream = get(server, "/api/agents/alpha/logs?stream=all", token);
      assertEquals(400, badStream.statusCode(), badStream.body());

      HttpResponse<String> missing = get(server, "/api/agents/ghost/logs?stream=out", token);
      assertEquals(200, missing.statusCode(), missing.body());
      JsonNode missingBody = mapper.readTree(missing.body());
      assertEquals("", missingBody.path("content").asText());
      assertEquals("out", missingBody.path("stream").asText());

      HttpResponse<String> errLog = get(server, "/api/agents/alpha/logs?stream=err&tail=10", token);
      assertEquals(200, errLog.statusCode(), errLog.body());
      JsonNode errBody = mapper.readTree(errLog.body());
      assertEquals("err", errBody.path("stream").asText());
      assertEquals("alpha/err.log", errBody.path("path").asText().replace('\\', '/'));
      assertTrue(errBody.path("content").asText().contains("err-only-1"));
      assertTrue(errBody.path("content").asText().contains("err-only-2"));
      assertFalse(errBody.path("content").asText().contains("SECRET-SIBLING"));
      assertFalse(errBody.path("content").asText().contains("L1"));

      HttpResponse<String> outCap = get(
          server,
          "/api/agents/alpha/logs?stream=out&tail=" + (FleetService.MAX_LOG_TAIL + 100),
          token);
      assertEquals(200, outCap.statusCode(), outCap.body());
      JsonNode outBody = mapper.readTree(outCap.body());
      assertEquals("out", outBody.path("stream").asText());
      assertEquals(FleetService.MAX_LOG_TAIL, outBody.path("tail").asInt());
      String content = outBody.path("content").asText();
      assertFalse(content.contains("SECRET-SIBLING"));
      assertFalse(content.startsWith("L1"));
      long nonEmpty = java.util.Arrays.stream(content.split("\n", -1))
          .filter(s -> !s.isEmpty())
          .count();
      assertEquals(FleetService.MAX_LOG_TAIL, nonEmpty);
      assertTrue(content.contains("L" + (FleetService.MAX_LOG_TAIL + 50)));
    }
  }

  @Test
  void createAgentRejectsDuplicateAndInvalidName() throws Exception {
    Path remote = initLocalGitRepo(gitFixtureRoot.resolve("remote-dup"));
    String token = bootstrapClearedSession("password123");
    String gitUrl = remote.toAbsolutePath().toString().replace('\\', '/');

    try (AdminHttpServer server = AdminHttpServer.start("127.0.0.1", 0, stateDir, configDir, checkoutDir, adminDir)) {
      String ok = mapper.createObjectNode()
          .put("name", "worker-one")
          .put("gitUrl", gitUrl)
          .toString();
      assertEquals(201, post(server, "/api/agents", ok, token).statusCode());

      HttpResponse<String> dup = post(server, "/api/agents", ok, token);
      assertEquals(409, dup.statusCode(), dup.body());
      assertTrue(dup.body().contains("already exists"));

      String badName = mapper.createObjectNode()
          .put("name", "bad name!")
          .put("gitUrl", gitUrl)
          .toString();
      HttpResponse<String> invalid = post(server, "/api/agents", badName, token);
      assertEquals(400, invalid.statusCode(), invalid.body());
      assertTrue(invalid.body().toLowerCase().contains("invalid"));
      assertFalse(Files.exists(workerJson("bad name!.json")));
    }
  }

  private static Path initLocalGitRepo(Path dir) throws Exception {
    Files.createDirectories(dir);
    run(dir, "git", "init");
    run(dir, "git", "config", "user.email", "test@example.com");
    run(dir, "git", "config", "user.name", "Test");
    Files.writeString(dir.resolve("README.md"), "fixture\n");
    run(dir, "git", "add", "README.md");
    run(dir, "git", "commit", "-m", "init");
    return dir;
  }

  private static void run(Path cwd, String... command) throws Exception {
    List<String> cmd = new ArrayList<>();
    for (String c : command) {
      cmd.add(c);
    }
    ProcessBuilder pb = new ProcessBuilder(cmd);
    pb.directory(cwd.toFile());
    pb.redirectErrorStream(true);
    Process p = pb.start();
    String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    if (!p.waitFor(30, TimeUnit.SECONDS)) {
      p.destroyForcibly();
      throw new IllegalStateException("timed out: " + String.join(" ", cmd));
    }
    if (p.exitValue() != 0) {
      throw new IllegalStateException(String.join(" ", cmd) + " failed: " + out);
    }
  }

  private String bootstrapClearedSession(String password) throws Exception {
    AdminAuthStore store = new AdminAuthStore(adminDir);
    store.changePassword(password.toCharArray());
    AdminAuthStore.PendingEnroll pending = store.beginEnroll("Primary");
    store.confirmEnroll(Totp.generateCode(pending.secret(), Instant.now().getEpochSecond() / 30));
    return store.jwt().issueFull(store.username(), false, false, AdminJwt.DEFAULT_TTL_SECONDS);
  }

  private static JsonNode findByName(JsonNode agents, String name) {
    for (JsonNode agent : agents) {
      if (name.equals(agent.path("name").asText())) {
        return agent;
      }
    }
    throw new AssertionError("missing agent " + name);
  }

  private HttpResponse<String> get(AdminHttpServer server, String path, String bearer) throws Exception {
    HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(trimSlash(server.baseUrl()) + path))
        .timeout(Duration.ofSeconds(2))
        .GET();
    if (bearer != null) {
      b.header("Authorization", "Bearer " + bearer);
    }
    return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> patch(AdminHttpServer server, String path, String json, String bearer)
      throws Exception {
    HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(trimSlash(server.baseUrl()) + path))
        .timeout(Duration.ofSeconds(2))
        .header("Content-Type", "application/json")
        .method("PATCH", HttpRequest.BodyPublishers.ofString(json));
    if (bearer != null) {
      b.header("Authorization", "Bearer " + bearer);
    }
    return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(AdminHttpServer server, String path, String json, String bearer)
      throws Exception {
    HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(trimSlash(server.baseUrl()) + path))
        .timeout(Duration.ofSeconds(60))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(json));
    if (bearer != null) {
      b.header("Authorization", "Bearer " + bearer);
    }
    return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> delete(AdminHttpServer server, String path, String bearer) throws Exception {
    HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(trimSlash(server.baseUrl()) + path))
        .timeout(Duration.ofSeconds(5))
        .header("Content-Type", "application/json")
        .method("DELETE", HttpRequest.BodyPublishers.ofString("{}"));
    if (bearer != null) {
      b.header("Authorization", "Bearer " + bearer);
    }
    return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static String trimSlash(String base) {
    return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
  }
}
