package com.agentrunner;

import com.agentrunner.admin.AdminHttpServer;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.ConsoleHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

public final class App {
  private static final Logger LOG = Logger.getLogger(App.class.getName());

  public static void main(String[] args) throws Exception {
    configureLogging();
    Args parsed = Args.parse(args);
    if (parsed.help()) {
      printUsage();
      return;
    }

    Path configDir = parsed.configDir().toAbsolutePath().normalize();
    Path stateDir = parsed.stateDir().toAbsolutePath().normalize();

    LOG.info(() -> "configDir=" + configDir);
    LOG.info(() -> "stateDir=" + stateDir);
    LOG.info(() -> "agentCommand=" + parsed.agentCommand());
    LOG.info(() -> "interactive=" + parsed.interactive());
    LOG.info(() -> "adminHttp=" + parsed.adminHttp()
        + " bind=" + parsed.adminBind()
        + " port=" + parsed.adminPort());
    LOG.info(() -> "workerOsUser=" + (parsed.workerOsUser() == null ? "(none)" : parsed.workerOsUser()));

    Path workersDir = ConfigLoader.ensureWorkersDir(configDir);
    LOG.info(() -> "workersDir=" + workersDir);
    ConfigLoader configs = new ConfigLoader(workersDir);
    StateStore state = new StateStore(stateDir);
    ProcessController processes = new ProcessController(
        parsed.agentCommand(), stateDir, parsed.workerOsUser());
    WorkerOrchestrator orchestrator = new WorkerOrchestrator(configs, state, processes);
    AtomicBoolean stopped = new AtomicBoolean(false);
    AtomicReference<AdminHttpServer> adminRef = new AtomicReference<>();

    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
      stopAdmin(adminRef);
      stopOnce(orchestrator, stopped, "shutdown hook");
    }));

    try {
      AdminHttpServer admin = startAdminHttp(parsed);
      if (admin != null) {
        adminRef.set(admin);
      }

      orchestrator.bootstrap();
      try (ConfigWatcher watcher = new ConfigWatcher(workersDir, orchestrator, processes.logRotator())) {
        if (parsed.interactive()) {
          runInteractive(watcher, orchestrator, stopped, parsed.healthCheckSeconds());
        } else {
          LOG.info("Watching for worker config changes");
          watcher.run(parsed.healthCheckSeconds());
        }
      }
    } finally {
      stopAdmin(adminRef);
    }
  }

  private static AdminHttpServer startAdminHttp(Args parsed) {
    if (!parsed.adminHttp()) {
      LOG.info("Admin HTTP disabled");
      return null;
    }
    try {
      Path configDir = parsed.configDir().toAbsolutePath().normalize();
      Path checkoutDir = configDir.getParent() == null
          ? configDir.resolveSibling("checkout")
          : configDir.getParent().resolve("checkout");
      return AdminHttpServer.start(
          parsed.adminBind(),
          parsed.adminPort(),
          parsed.stateDir().toAbsolutePath().normalize(),
          configDir,
          checkoutDir);
    } catch (Exception e) {
      LOG.log(Level.SEVERE,
          "Admin HTTP failed to bind on " + parsed.adminBind() + ":" + parsed.adminPort()
              + "; continuing without console",
          e);
      return null;
    }
  }

  private static void stopAdmin(AtomicReference<AdminHttpServer> adminRef) {
    AdminHttpServer admin = adminRef.getAndSet(null);
    if (admin != null) {
      admin.close();
    }
  }

  private static void runInteractive(
      ConfigWatcher watcher,
      WorkerOrchestrator orchestrator,
      AtomicBoolean stopped,
      long healthCheckSeconds
  ) throws Exception {
    Thread watchThread = new Thread(() -> {
      try {
        LOG.info("Watching for worker config changes");
        watcher.run(healthCheckSeconds);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      } catch (Exception e) {
        LOG.log(Level.SEVERE, "Config watcher failed", e);
      }
    }, "config-watcher");
    watchThread.setDaemon(true);
    watchThread.start();

    System.out.println("Interactive mode. Type 'exit' and press Enter to stop all workers and quit.");
    BufferedReader in = new BufferedReader(new InputStreamReader(System.in, Charset.defaultCharset()));
    String line;
    while ((line = in.readLine()) != null) {
      if (line.trim().equalsIgnoreCase("exit")) {
        break;
      }
      if (!line.isBlank()) {
        System.out.println("Unknown command. Type 'exit' to quit.");
      }
    }

    stopOnce(orchestrator, stopped, "exit command");
    watchThread.interrupt();
    watchThread.join(5_000);
  }

  private static void stopOnce(WorkerOrchestrator orchestrator, AtomicBoolean stopped, String reason) {
    if (!stopped.compareAndSet(false, true)) {
      return;
    }
    try {
      LOG.info(() -> "Stopping all workers (" + reason + ")");
      orchestrator.stopAll();
    } catch (Exception e) {
      LOG.log(Level.SEVERE, "Failed stopping workers (" + reason + ")", e);
    }
  }

  private static void configureLogging() {
    Logger root = Logger.getLogger("");
    root.setLevel(Level.INFO);
    if (root.getHandlers().length == 0) {
      ConsoleHandler handler = new ConsoleHandler();
      handler.setFormatter(new SimpleFormatter());
      root.addHandler(handler);
    }
  }

  private static void printUsage() {
    System.out.println("""
        agent-runner — start/stop Cursor agent workers from JSON configs

        Usage:
          java -jar agent-runner.jar --config-dir <dir> --state-dir <dir> [options]

        Options:
          --config-dir <dir>     Config root (worker JSON under <dir>/workers; required)
          --state-dir <dir>      Folder for per-worker state (required)
          --log-dir <dir>        Ignored (logs live under <state-dir>/<name>/); kept for old scripts
          --agent-command <cmd>  Cursor agent CLI (default: agent)
          --health-check-seconds Health poll interval (default: 10)
          --interactive          Read stdin; type 'exit' to stop all workers and quit
          --admin-http           Enable admin console HTTP (default; or ADMIN_HTTP=1)
          --no-admin-http        Disable admin console HTTP (or ADMIN_HTTP=0)
          --admin-bind <host>    Admin bind address (default: 127.0.0.1 or ADMIN_BIND)
          --admin-port <port>    Admin HTTP port (default: 7400 or ADMIN_PORT; 0 = ephemeral)
          --worker-os-user <u>   Run workers as this OS user (Linux/Docker; or WORKER_OS_USER)
          --help                 Show this help

        Worker JSON (filename without .json is the worker name):
          {
            "work_directory": "/home/you/my-project",
            "enabled": true,
            "api_key": "optional-cursor-api-key",
            "connect_workspace": false
          }

        connect_workspace: when true, passes --connect-workspace to `agent worker`.

        Auth: api_key in JSON, else CURSOR_AGENT_HELPER_API_KEY, else CURSOR_API_KEY.
        The resolved key is passed to the worker as CURSOR_API_KEY (never written to state).

        Per-worker state layout:
          <state-dir>/<name>/worker.json
          <state-dir>/<name>/data/
          <state-dir>/<name>/out.log
          <state-dir>/<name>/err.log
          <state-dir>/index.json

        Runtime layout (after mvn package):
          runtime/executable/agent-runner.jar
          runtime/service/*.cmd     Windows: NSSM install/start/stop + run.cmd
          runtime/service/*.sh      Linux: systemd install/start/stop + run.sh
          runtime/config/workers/*.json
          runtime/admin/admin-auth.json
          runtime/state/<name>/…
          runtime/checkout/

        Also: Docker Compose under docker/ for Linux containers.
        """);
  }

  record Args(
      Path configDir,
      Path stateDir,
      String agentCommand,
      long healthCheckSeconds,
      boolean interactive,
      boolean adminHttp,
      String adminBind,
      int adminPort,
      String workerOsUser,
      boolean help
  ) {
    static Args parse(String[] args) {
      Path configDir = null;
      Path stateDir = null;
      String agentCommand = "agent";
      long healthCheckSeconds = 10;
      boolean interactive = false;
      boolean adminHttp = envTruthy("ADMIN_HTTP", true);
      String adminBind = envOr("ADMIN_BIND", "127.0.0.1");
      int adminPort = 7400;
      String workerOsUser = blankToNull(System.getenv("WORKER_OS_USER"));
      String envPortRaw = System.getenv("ADMIN_PORT");
      if (envPortRaw != null && !envPortRaw.isBlank()) {
        Integer parsedEnvPort = parsePort(envPortRaw);
        if (parsedEnvPort == null) {
          LOG.warning("Invalid ADMIN_PORT; admin HTTP will be disabled");
          adminHttp = false;
        } else {
          adminPort = parsedEnvPort;
        }
      }
      boolean help = false;

      for (int i = 0; i < args.length; i++) {
        switch (args[i]) {
          case "--help", "-h" -> help = true;
          case "--interactive" -> interactive = true;
          case "--admin-http" -> adminHttp = true;
          case "--no-admin-http" -> adminHttp = false;
          case "--config-dir" -> configDir = Path.of(requireValue(args, ++i, "--config-dir"));
          case "--state-dir" -> stateDir = Path.of(requireValue(args, ++i, "--state-dir"));
          case "--log-dir" -> requireValue(args, ++i, "--log-dir"); // unused; logs under state-dir/<name>/
          case "--agent-command" -> agentCommand = requireValue(args, ++i, "--agent-command");
          case "--health-check-seconds" ->
              healthCheckSeconds = Long.parseLong(requireValue(args, ++i, "--health-check-seconds"));
          case "--admin-bind" -> adminBind = requireValue(args, ++i, "--admin-bind");
          case "--worker-os-user" -> workerOsUser = blankToNull(requireValue(args, ++i, "--worker-os-user"));
          case "--admin-port" -> {
            Integer parsedPort = parsePort(requireValue(args, ++i, "--admin-port"));
            if (parsedPort == null) {
              LOG.warning("Invalid --admin-port; admin HTTP will be disabled");
              adminHttp = false;
            } else {
              adminPort = parsedPort;
            }
          }
          default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
        }
      }

      if (help) {
        return new Args(null, null, agentCommand, healthCheckSeconds, interactive,
            adminHttp, adminBind, adminPort, workerOsUser, true);
      }
      if (configDir == null || stateDir == null) {
        throw new IllegalArgumentException("--config-dir and --state-dir are required");
      }
      return new Args(configDir, stateDir, agentCommand, healthCheckSeconds, interactive,
          adminHttp, adminBind, adminPort, workerOsUser, false);
    }

    private static String blankToNull(String value) {
      return value == null || value.isBlank() ? null : value.trim();
    }

    private static String requireValue(String[] args, int index, String flag) {
      if (index >= args.length) {
        throw new IllegalArgumentException(flag + " requires a value");
      }
      return args[index];
    }

    private static String envOr(String name, String defaultValue) {
      String value = System.getenv(name);
      return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private static boolean envTruthy(String name, boolean defaultValue) {
      String value = System.getenv(name);
      if (value == null || value.isBlank()) {
        return defaultValue;
      }
      return switch (value.trim().toLowerCase()) {
        case "0", "false", "no", "off" -> false;
        case "1", "true", "yes", "on" -> true;
        default -> defaultValue;
      };
    }

    private static Integer parsePort(String raw) {
      try {
        int port = Integer.parseInt(raw.trim());
        if (port < 0 || port > 65535) {
          return null;
        }
        return port;
      } catch (NumberFormatException e) {
        return null;
      }
    }
  }
}
