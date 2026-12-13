FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /workspace

COPY contracts/proto /workspace/contracts/proto
COPY services/bank-core /workspace/services/bank-core

WORKDIR /workspace/services/bank-core
RUN chmod +x gradlew && ./gradlew bootJar --no-daemon

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0"

COPY --from=builder /workspace/services/bank-core/build/libs/*.jar app.jar

EXPOSE 8082 50052
ENTRYPOINT ["java", "-jar", "app.jar"]
