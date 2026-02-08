# Build stage
FROM --platform=$BUILDPLATFORM eclipse-temurin:17-jdk-jammy AS builder
WORKDIR /build
COPY mvnw .
COPY .mvn .mvn
COPY pom.xml .
COPY src src

RUN ./mvnw package -DskipTests
RUN java -Djarmode=layertools -jar target/*.jar extract

# Run stage
FROM --platform=$TARGETPLATFORM eclipse-temurin:17-jre-jammy
WORKDIR /app

# Add non-root user for security
RUN addgroup --system javauser && adduser --system --ingroup javauser javauser
USER javauser

# Copy layers for better caching
COPY --from=builder build/dependencies/ ./
COPY --from=builder build/spring-boot-loader/ ./
COPY --from=builder build/snapshot-dependencies/ ./
COPY --from=builder build/application/ ./

EXPOSE 8882
ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]