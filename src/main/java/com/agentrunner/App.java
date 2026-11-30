package com.agentrunner;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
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
    Path logDir = parsed.logDir().toAbsolutePath().normalize();

    LOG.info(() -> "configDir=" + configDir);
    LOG.info(() -> "stateDir=" + stateDir);
    LOG.info(() -> "logDir=" + logDir);
    LOG.info(() -> "agentCommand=" + parsed.agentCommand());
    LOG.info(() -> "interactive=" + parsed.interactive());

    Path workerDataRoot = stateDir.resolve("data");
    ConfigLoader configs = new ConfigLoader(configDir);
    StateStore state = new StateStore(stateDir);
    ProcessController processes = new ProcessController(parsed.agentCommand(), logDir, workerDataRoot);
    WorkerOrchestrator orchestrator = new WorkerOrchestrator(configs, state, processes);
    AtomicBoolean stopped = new AtomicBoolean(false);

    Runtime.getRuntime().addShutdownHook(new Thread(() -> stopOnce(orchestrator, stopped, "shutdown hook")));

    orchestrator.bootstrap();
    try (ConfigWatcher watcher = new ConfigWatcher(configDir, orchestrator, processes.logRotator())) {
      if (parsed.interactive()) {
        runInteractive(watcher, orchestrator, stopped, parsed.healthCheckSeconds());
      } else {
        LOG.info("Watching for worker config changes");
        watcher.run(parsed.healthCheckSeconds());
      }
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
          --config-dir <dir>     Folder of worker JSON files (required)
          --state-dir <dir>      Folder for runtime state JSON (required)
          --log-dir <dir>        Worker stdout/stderr logs (default: <state-dir>/log)
          --agent-command <cmd>  Cursor agent CLI (default: agent)
          --health-check-seconds Health poll interval (default: 10)
          --interactive          Read stdin; type 'exit' to stop all workers and quit
          --help                 Show this help

        Worker JSON (filename without .json is the worker name):
          {
            "work_directory": "/home/you/my-project",
            "enabled": true,
            "api_key": "optional-cursor-api-key"
          }

        Auth: api_key in JSON, else CURSOR_AGENT_HELPER_API_KEY, else CURSOR_API_KEY.
        The resolved key is passed to the worker as CURSOR_API_KEY (never written to state).

        Runtime layout (after mvn package):
          runtime/executable/agent-runner.jar
          runtime/service/*.cmd     Windows: NSSM install/start/stop + run.cmd
          runtime/service/*.sh      Linux: systemd install/start/stop + run.sh
          runtime/config/*.json
          runtime/state/{log,data}
          runtime/checkout/

        Also: Docker Compose under docker/ for Linux containers.
        """);
  }

  record Args(
      Path configDir,
      Path stateDir,
      Path logDir,
      String agentCommand,
      long healthCheckSeconds,
      boolean interactive,
      boolean help
  ) {
    static Args parse(String[] args) {
      Path configDir = null;
      Path stateDir = null;
      Path logDir = null;
      String agentCommand = "agent";
      long healthCheckSeconds = 10;
      boolean interactive = false;
      boolean help = false;

      for (int i = 0; i < args.length; i++) {
        switch (args[i]) {
          case "--help", "-h" -> help = true;
          case "--interactive" -> interactive = true;
          case "--config-dir" -> configDir = Path.of(requireValue(args, ++i, "--config-dir"));
          case "--state-dir" -> stateDir = Path.of(requireValue(args, ++i, "--state-dir"));
          case "--log-dir" -> logDir = Path.of(requireValue(args, ++i, "--log-dir"));
          case "--agent-command" -> agentCommand = requireValue(args, ++i, "--agent-command");
          case "--health-check-seconds" ->
              healthCheckSeconds = Long.parseLong(requireValue(args, ++i, "--health-check-seconds"));
          default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
        }
      }

      if (help) {
        return new Args(null, null, null, agentCommand, healthCheckSeconds, interactive, true);
      }
      if (configDir == null || stateDir == null) {
        throw new IllegalArgumentException("--config-dir and --state-dir are required");
      }
      if (logDir == null) {
        logDir = stateDir.resolve("log");
      }
      return new Args(configDir, stateDir, logDir, agentCommand, healthCheckSeconds, interactive, false);
    }

    private static String requireValue(String[] args, int index, String flag) {
      if (index >= args.length) {
        throw new IllegalArgumentException(flag + " requires a value");
      }
      return args[index];
    }
  }
}
