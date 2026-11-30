#!/bin/sh
# 容器启动脚本：先拉起内嵌 Redis（缓存/店铺状态用，容器重启即清空，可接受），再启动后端。
# 监听端口由平台通过 PORT 环境变量注入（Render 等），application.yml 里是 ${PORT:8080}。
set -eu

REDIS_PORT="${SKY_REDIS_PORT:-6379}"

echo "启动内嵌 Redis，端口 ${REDIS_PORT}"
redis-server \
  --port "${REDIS_PORT}" \
  --bind 127.0.0.1 \
  --save "" \
  --appendonly no \
  --maxmemory 64mb \
  --maxmemory-policy allkeys-lru \
  --daemonize yes \
  --dir /tmp

# 等待 Redis 就绪，最多 15 秒；就绪不了也不阻塞应用启动（业务侧有默认值兜底）
i=0
while [ "$i" -lt 15 ]; do
  if redis-cli -p "${REDIS_PORT}" ping >/dev/null 2>&1; then
    echo "Redis 就绪"
    break
  fi
  i=$((i + 1))
  sleep 1
done

echo "启动后端，监听端口 ${PORT:-8080}"
# 注意：脚本开了 set -u，未定义的变量会直接中止容器启动，
# 所以 JAVA_OPTS 必须用 ${JAVA_OPTS:-} 兜底（不设也是合法情况）。
# shellcheck disable=SC2086
exec java ${JAVA_OPTS:-} -jar /app/app.jar
