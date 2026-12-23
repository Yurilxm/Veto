# Veto - Android/Kotlin (Gradle + Kotlin Compose)
FROM gradle:8.7-jdk17 AS builder

WORKDIR /app

# Copy Gradle files first for caching
COPY gradle/ gradle/
COPY gradlew gradlew.bat settings.gradle.kts build.gradle.kts gradle.properties ./
COPY app/build.gradle.kts app/

# Download dependencies (cached layer)
RUN ./gradlew :app:dependencies --no-daemon

# Copy source
COPY . .

# Build debug APK
RUN ./gradlew :app:assembleDebug --no-daemon

# Runtime stage (just for running tests/lint)
FROM gradle:8.7-jdk17 AS runtime
WORKDIR /app
COPY --from=builder /app .
CMD ["./gradlew", "test", "--no-daemon"]