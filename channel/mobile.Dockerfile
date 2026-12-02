# 모바일 앱 서버 이미지 (모바일 앱 API). 빌드 컨텍스트는 저장소 루트다. (docker build -f channel/mobile.Dockerfile .)
# 웹 채널계(channel/Dockerfile)와 같은 모듈(고객·상품·청약)을 쓰지만 MCP 모듈은 넣지 않는다.
FROM eclipse-temurin:17-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY auth-server/build.gradle auth-server/build.gradle
COPY channel channel
RUN ./gradlew :channel:channel-mobile-app:bootJar --no-daemon -x test

FROM eclipse-temurin:17-jre
ENV TZ=Asia/Seoul
WORKDIR /app
RUN useradd --system --uid 10001 app
COPY --from=build /workspace/channel/channel-mobile-app/build/libs/insur-channel-mobile.jar app.jar
USER app
EXPOSE 8083
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
