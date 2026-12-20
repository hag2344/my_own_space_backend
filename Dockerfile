# ===== 1단계: 빌드 (JDK) =====
FROM eclipse-temurin:17-jdk-jammy AS build
WORKDIR /app

# 의존성은 build.gradle 이 바뀔 때만 다시 받도록 소스보다 먼저 복사 (레이어 캐시)
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
# Windows 에서 체크아웃하면 줄바꿈이 CRLF 일 수 있어 LF 로 맞춘다
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null

# 테스트는 CI 에서 실행하므로 여기서는 실행 파일만 만든다
COPY src ./src
RUN ./gradlew --no-daemon bootJar && cp build/libs/*-SNAPSHOT.jar app.jar

# ===== 2단계: 실행 (JRE 만 포함, 소스/빌드 도구 없음) =====
FROM eclipse-temurin:17-jre-jammy
WORKDIR /app

# root 가 아닌 전용 사용자로 실행
RUN useradd --system --no-create-home app
COPY --from=build /app/app.jar ./app.jar
USER app

EXPOSE 8080

# 메모리 512MB 서버 기준: 힙은 절반까지만 (나머지는 클래스/스레드/네트워크 버퍼용)
# 메모리가 바닥나면 멈춘 채 버티지 않고 종료해서 플랫폼이 다시 띄우게 한다
CMD ["java", "-XX:MaxRAMPercentage=50", "-XX:+UseSerialGC", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]
