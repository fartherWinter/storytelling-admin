#!/bin/bash

echo "==============================================="
echo "  启动核心系统管理服务"
echo "==============================================="

# 获取脚本所在目录
SCRIPT_DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
cd "$SCRIPT_DIR/../../../../"

echo "当前目录: $(pwd)"
echo "启动时间: $(date)"
echo

# 检查Java环境
if ! command -v java &> /dev/null; then
    echo "错误: 未找到Java环境，请先安装Java 17或更高版本"
    exit 1
fi

# 检查Java版本
JAVA_VERSION=$(java -version 2>&1 | awk -F '"' '/version/ {print $2}' | awk -F '.' '{print $1}')
if [ "$JAVA_VERSION" -lt 17 ]; then
    echo "错误: Java版本过低，需要Java 17或更高版本，当前版本: $JAVA_VERSION"
    exit 1
fi

echo "Java版本检查通过: $JAVA_VERSION"
echo

# 设置JVM参数
JVM_OPTS="-Xms512m -Xmx1024m -XX:+UseG1GC -XX:+UseStringDeduplication"
JVM_OPTS="$JVM_OPTS -XX:+PrintGCDetails -XX:+PrintGCTimeStamps -Xloggc:logs/gc.log"
JVM_OPTS="$JVM_OPTS -Dspring.profiles.active=dev"
JVM_OPTS="$JVM_OPTS -Dfile.encoding=UTF-8"
JVM_OPTS="$JVM_OPTS -Duser.timezone=Asia/Shanghai"

# 创建日志目录
mkdir -p logs

echo "正在启动核心系统管理服务..."
echo "JVM参数: $JVM_OPTS"
echo

# 启动服务
nohup java $JVM_OPTS -jar storytelling-system-1.0.0.jar > logs/system-service.log 2>&1 &

# 获取进程ID
PID=$!
echo "服务已启动，进程ID: $PID"
echo "日志文件: logs/system-service.log"
echo "GC日志文件: logs/gc.log"
echo

# 等待几秒检查服务是否正常启动
sleep 5

if ps -p $PID > /dev/null; then
    echo "✓ 服务启动成功！"
    echo "✓ 服务地址: http://localhost:8081/system"
    echo "✓ API文档: http://localhost:8081/system/swagger-ui.html"
    echo "✓ 健康检查: http://localhost:8081/system/actuator/health"
else
    echo "✗ 服务启动失败，请检查日志文件: logs/system-service.log"
    exit 1
fi

echo
echo "使用以下命令查看日志:"
echo "  tail -f logs/system-service.log"
echo
echo "使用以下命令停止服务:"
echo "  kill $PID"
echo