FROM eclipse-temurin:21-jdk

WORKDIR /service

COPY src ./src
RUN mkdir -p out && javac -d out src/main/java/in/virbm/webhook/WebhookServer.java

ENV PORT=8000
ENV WEBHOOK_FILE_PATH=/data/webhook-events.ndjson
EXPOSE 8000

CMD ["java", "-cp", "out", "in.virbm.webhook.WebhookServer"]
