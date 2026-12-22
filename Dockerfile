# 서버용 앱 이미지. GitHub Actions가 빌드해 GHCR에 올린다(.github/workflows/build-image.yml).
# 프로필·접속 정보·비밀값은 이미지에 넣지 않고 실행할 때 환경변수로 받는다(docs/docker/configuration.md).

FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY src src

# Gradle 캐시(배포판·의존성 jar)는 BuildKit 캐시 마운트로 빌드 사이에 유지해, 소스만 바뀌면 다시 받지 않는다.
# ("gradle dependencies"로 층을 나누는 방식은 jar를 받지 않아 효과가 없었다.)
# 테스트는 DB가 필요하므로 이미지 빌드에서는 돌리지 않는다(bootJar는 test에 의존하지 않는다).
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon bootJar && cp build/libs/*.jar app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --no-create-home app
WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
USER app
EXPOSE 8080
# 힙은 컨테이너 메모리 한도(Compose mem_limit)의 비율로 잡는다. 힙 밖 메모리(메타스페이스·스레드 등)를 위해 40%를 남긴다.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-jar", "/app/app.jar"]
