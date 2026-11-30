FROM eclipse-temurin:21-jdk-jammy

# git + gh (GitHub CLI) for agent/fleet GitHub operations inside the container.
RUN apt-get update \
  && apt-get install -y --no-install-recommends \
       ca-certificates curl git gnupg openssh-client \
  && curl -fsSL https://cli.github.com/packages/githubcli-archive-keyring.gpg \
       -o /usr/share/keyrings/githubcli-archive-keyring.gpg \
  && chmod go+r /usr/share/keyrings/githubcli-archive-keyring.gpg \
  && echo "deb [arch=$(dpkg --print-architecture) signed-by=/usr/share/keyrings/githubcli-archive-keyring.gpg] https://cli.github.com/packages stable main" \
       > /etc/apt/sources.list.d/github-cli.list \
  && apt-get update \
  && apt-get install -y --no-install-recommends gh maven \
  && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# Mock Cursor agent CLI for lifecycle tests / compose demos.
COPY docker/mock-agent.sh /tmp/mock-agent.sh
COPY docker/entrypoint-git.sh /usr/local/bin/entrypoint-git.sh
RUN sed -i 's/\r$//' /tmp/mock-agent.sh /usr/local/bin/entrypoint-git.sh \
  && cp /tmp/mock-agent.sh /usr/local/bin/mock-agent \
  && cp /tmp/mock-agent.sh /usr/local/bin/agent \
  && chmod +x /usr/local/bin/mock-agent /usr/local/bin/agent /usr/local/bin/entrypoint-git.sh

COPY pom.xml ./
COPY src ./src
COPY service ./service
COPY docker ./docker

RUN mvn -q -DskipTests package \
  && chmod +x /app/runtime/service/*.sh || true

ENV AGENT_COMMAND=mock-agent \
    JAVA_BIN=/opt/java/openjdk/bin/java

ENTRYPOINT ["/usr/local/bin/entrypoint-git.sh"]

# Default: non-interactive supervisor (compose overrides volumes as needed).
CMD ["java", "-jar", "/app/runtime/executable/agent-runner.jar", \
     "--config-dir", "/app/runtime/config", \
     "--state-dir", "/app/runtime/state", \
     "--log-dir", "/app/runtime/state/log", \
     "--agent-command", "mock-agent"]
