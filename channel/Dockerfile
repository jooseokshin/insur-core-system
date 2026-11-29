# 채널계 이미지 (다이렉트 고객 API + MCP 서버). 빌드 컨텍스트는 저장소 루트다. (docker build -f channel/Dockerfile .)
# 모듈 7개를 실행 jar 하나로 묶는다. 기간계 소스(src)는 복사하지 않는다: 채널계는 기간계를 HTTP 로만 부른다.
FROM eclipse-temurin:17-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY auth-server/build.gradle auth-server/build.gradle
COPY channel channel
RUN ./gradlew :channel:channel-app:bootJar --no-daemon -x test

FROM eclipse-temurin:17-jre
ENV TZ=Asia/Seoul
WORKDIR /app
RUN useradd --system --uid 10001 app
COPY --from=build /workspace/channel/channel-app/build/libs/insur-channel.jar app.jar
USER app
EXPOSE 8082
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
