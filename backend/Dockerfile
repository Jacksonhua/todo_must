# ---- 构建阶段 ----
#
# 方式一（本文件）：容器内构建，可复现，第一次要下依赖。
# 方式二（Dockerfile.prebuilt）：本机先 mvn package，Docker 只装 jar，几秒完成。
FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /build

# 国内网络走阿里云镜像；不要 COPY 本机 ~/.m2/settings.xml（里面有私服凭据）
COPY settings-docker.xml /root/.m2/settings.xml

# 先只拷 pom 预热依赖层，改代码时不必重下依赖
COPY pom.xml ./
# 不加 -q：依赖下载本来就可能几分钟，保留进度才看得出是慢还是卡死
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B -q clean package -DskipTests

# ---- 运行阶段 ----
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

# 业务时区固定为 Asia/Shanghai，不跟宿主机的 TZ 走
ENV TZ=Asia/Shanghai
RUN apk add --no-cache tzdata && cp /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone

COPY --from=builder /build/target/duotodo-backend-*.jar /app/app.jar

# 以非 root 运行
RUN addgroup -S app && adduser -S app -G app
USER app

EXPOSE 8080

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseContainerSupport"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
