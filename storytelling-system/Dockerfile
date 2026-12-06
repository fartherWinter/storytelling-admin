# 使用OpenJDK 17作为基础镜像
FROM openjdk:17-jdk-slim

# 设置维护者信息
LABEL maintainer="chennian <chennian@storytelling.com>"
LABEL description="核心系统管理服务"
LABEL version="1.0.0"

# 设置工作目录
WORKDIR /app

# 创建应用用户（安全考虑）
RUN groupadd -r storytelling && useradd -r -g storytelling storytelling

# 安装必要的工具
RUN apt-get update && apt-get install -y \
    curl \
    wget \
    && rm -rf /var/lib/apt/lists/*

# 设置时区
ENV TZ=Asia/Shanghai
RUN ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone

# 复制jar包
COPY target/storytelling-system-*.jar app.jar

# 创建日志目录
RUN mkdir -p /app/logs && chown -R storytelling:storytelling /app

# 设置JVM参数
ENV JAVA_OPTS="-Xms512m -Xmx1024m -XX:+UseG1GC -XX:+UseStringDeduplication"
ENV JAVA_OPTS="$JAVA_OPTS -XX:+PrintGCDetails -XX:+PrintGCTimeStamps -Xloggc:/app/logs/gc.log"
ENV JAVA_OPTS="$JAVA_OPTS -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai"

# 设置Spring配置
ENV SPRING_PROFILES_ACTIVE=docker
ENV SERVER_PORT=8081

# 暴露端口
EXPOSE 8081

# 健康检查
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD curl -f http://localhost:8081/system/actuator/health || exit 1

# 切换到应用用户
USER storytelling

# 启动应用
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]