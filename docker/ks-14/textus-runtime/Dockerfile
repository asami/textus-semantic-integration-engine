FROM eclipse-temurin:21-jre

ARG COURSIER_VERSION=v2.1.24
ARG TEXTUS_CHANNEL=https://www.simplemodeling.org/repository/textus/coursier-channel.json

ENV PATH="/root/.local/share/coursier/bin:${PATH}"

RUN apt-get update \
 && apt-get install -y --no-install-recommends curl gzip ca-certificates \
 && rm -rf /var/lib/apt/lists/*

RUN mkdir -p /opt/coursier \
 && curl -fsSL "https://github.com/coursier/coursier/releases/download/${COURSIER_VERSION}/coursier.jar" -o /opt/coursier/coursier.jar \
 && printf '%s\n' '#!/bin/sh' 'exec java -jar /opt/coursier/coursier.jar "$@"' > /usr/local/bin/cs \
 && chmod +x /usr/local/bin/cs \
 && cs install --channel "${TEXTUS_CHANNEL}" textus cncf

WORKDIR /workspace

CMD ["textus", "server", "textus-semantic-integration-engine.car"]
