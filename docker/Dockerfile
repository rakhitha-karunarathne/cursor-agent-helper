FROM eclipse-temurin:21-jdk-jammy

# git + gh for agent/fleet GitHub ops; docker CLI client for optional remote DOCKER_HOST=ssh://…
# util-linux provides runuser for optional WORKER_OS_USER isolation (ADR-016).
RUN apt-get update \
  && apt-get install -y --no-install-recommends \
       ca-certificates curl git gnupg openssh-client util-linux \
  && curl -fsSL https://cli.github.com/packages/githubcli-archive-keyring.gpg \
       -o /usr/share/keyrings/githubcli-archive-keyring.gpg \
  && chmod go+r /usr/share/keyrings/githubcli-archive-keyring.gpg \
  && echo "deb [arch=$(dpkg --print-architecture) signed-by=/usr/share/keyrings/githubcli-archive-keyring.gpg] https://cli.github.com/packages stable main" \
       > /etc/apt/sources.list.d/github-cli.list \
  && apt-get update \
  && apt-get install -y --no-install-recommends gh maven \
  && DOCKER_ARCH="$(dpkg --print-architecture)" \
  && case "${DOCKER_ARCH}" in amd64) DOCKER_ARCH=x86_64 ;; arm64) DOCKER_ARCH=aarch64 ;; esac \
  && curl -fsSL "https://download.docker.com/linux/static/stable/${DOCKER_ARCH}/docker-27.3.1.tgz" \
       | tar -xz -C /usr/local/bin --strip-components=1 docker/docker \
  && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# Mock Cursor agent CLI for lifecycle tests / compose demos.
COPY docker/mock-agent.sh /tmp/mock-agent.sh
COPY docker/entrypoint-git.sh /usr/local/bin/entrypoint-git.sh
RUN sed -i 's/\r$//' /tmp/mock-agent.sh /usr/local/bin/entrypoint-git.sh \
  && cp /tmp/mock-agent.sh /usr/local/bin/mock-agent \
  && cp /tmp/mock-agent.sh /usr/local/bin/agent \
  && chmod +x /usr/local/bin/mock-agent /usr/local/bin/agent /usr/local/bin/entrypoint-git.sh \
  && useradd --system --create-home --home-dir /home/agentworker --shell /usr/sbin/nologin agentworker \
  && mkdir -p /app/runtime/config /app/runtime/state /app/runtime/checkout \
  && chown -R root:root /app/runtime \
  && chmod 755 /app/runtime /app/runtime/config /app/runtime/state /app/runtime/checkout

COPY pom.xml ./
COPY src ./src
COPY service ./service
COPY docker ./docker

RUN mvn -q -DskipTests package \
  && chmod +x /app/runtime/service/*.sh || true

ENV AGENT_COMMAND=mock-agent \
    JAVA_BIN=/opt/java/openjdk/bin/java
# Optional: set WORKER_OS_USER=agentworker (see docker-compose.isolation.yml) so workers
# run as agentworker via runuser while the helper stays root for admin/log access.

ENTRYPOINT ["/usr/local/bin/entrypoint-git.sh"]

# Default: non-interactive supervisor (compose overrides volumes as needed).
# Helper runs as root in the image so it can chown + runuser when isolation is enabled.
CMD ["java", "-jar", "/app/runtime/executable/agent-runner.jar", \
     "--config-dir", "/app/runtime/config", \
     "--state-dir", "/app/runtime/state", \
     "--agent-command", "mock-agent"]
