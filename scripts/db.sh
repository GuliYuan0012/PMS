#!/usr/bin/env bash
# ============================================================
# 数据库客户端助手：解决容器内 mysql 客户端默认 latin1 导致中文变 ????
# 用法：
#   bash scripts/db.sh "SELECT * FROM sys_user LIMIT 5;"
#   bash scripts/db.sh            # 进入交互式终端
# ============================================================
set -euo pipefail
cd "$(dirname "$0")/.."
set -a; . ./.env; set +a

SQL="${1:-}"
if [ -n "$SQL" ]; then
  docker compose exec -T -e MYSQL_PWD="$DB_PASSWORD" mysql \
    mysql --default-character-set=utf8mb4 -u"$DB_USERNAME" "$DB_NAME" -e "$SQL"
else
  docker compose exec -e MYSQL_PWD="$DB_PASSWORD" mysql \
    mysql --default-character-set=utf8mb4 -u"$DB_USERNAME" "$DB_NAME"
fi