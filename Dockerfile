# syntax=docker/dockerfile:1
# 배포용 이미지: 프론트를 빌드해서 백엔드 jar 안에 넣고, 그 jar 하나를 실행한다.
# 단계를 나눠서(멀티 스테이지) 만들기 때문에, 빌드에만 쓰는 도구(Node, JDK, Gradle)는 마지막 이미지에 남지 않는다.
# 레포 루트에서 만든다: docker build -t what-to-eat .   (보통은 compose.prod.yaml이 대신 만든다)

# 1) 프론트 빌드: dist/에 index.html과 assets/가 생긴다.
FROM node:26-alpine AS frontend
WORKDIR /build/frontend
# 의존성 목록을 먼저 복사해서 설치한다. 코드만 바뀌었을 때는 이 단계를 다시 하지 않고 저장해 둔 결과(캐시)를 쓴다.
COPY frontend/package.json frontend/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY frontend/ ./
RUN npm run build

# 2) 백엔드 빌드: 프론트 빌드 결과를 static/에 넣고 실행용 jar를 만든다. Spring Boot는 static/의 파일을 그대로 내보낸다.
FROM eclipse-temurin:25-jdk AS backend
WORKDIR /build/backend
COPY backend/gradlew backend/settings.gradle backend/build.gradle ./
COPY backend/gradle ./gradle
COPY backend/src/main ./src/main
COPY --from=frontend /build/frontend/dist ./src/main/resources/static
# Gradle이 받은 라이브러리는 빌드 사이에 저장해 두고 다시 쓴다(cache). 테스트는 CI가 PR마다 돌리므로 여기서는 jar만 만든다.
RUN --mount=type=cache,target=/root/.gradle ./gradlew bootJar --no-daemon --console=plain

# 3) 실행: 자바 실행 환경(JRE)과 jar만 담는다. 혹시 앱이 뚫려도 피해가 작도록 관리자(root)가 아닌 사용자로 실행한다.
FROM eclipse-temurin:25-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=backend /build/backend/build/libs/what-to-eat-0.0.1-SNAPSHOT.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
