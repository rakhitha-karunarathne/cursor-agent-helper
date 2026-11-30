FROM eclipse-temurin:21-jdk-jammy

RUN apt-get update \
  && apt-get install -y --no-install-recommends git maven \
  && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# Mock Cursor agent CLI for lifecycle tests / compose demos.
COPY docker/mock-agent.sh /tmp/mock-agent.sh
RUN sed -i 's/\r$//' /tmp/mock-agent.sh \
  && cp /tmp/mock-agent.sh /usr/local/bin/mock-agent \
  && cp /tmp/mock-agent.sh /usr/local/bin/agent \
  && chmod +x /usr/local/bin/mock-agent /usr/local/bin/agent

COPY pom.xml ./
COPY src ./src
COPY service ./service
COPY docker ./docker

RUN mvn -q -DskipTests package \
  && chmod +x /app/runtime/service/*.sh || true

ENV AGENT_COMMAND=mock-agent \
    JAVA_BIN=/opt/java/openjdk/bin/java

# Default: non-interactive supervisor (compose overrides volumes as needed).
CMD ["java", "-jar", "/app/runtime/executable/agent-runner.jar", \
     "--config-dir", "/app/runtime/config", \
     "--state-dir", "/app/runtime/state", \
     "--log-dir", "/app/runtime/state/log", \
     "--agent-command", "mock-agent"]
