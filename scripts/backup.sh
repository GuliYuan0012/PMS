#!/usr/bin/env bash
# ============================================================
# PMS 每日备份脚本
# 作用：1) mysqldump 备份 MySQL 8 数据库  2) 打包上传目录
#      3) 只保留最近 7 天的备份
# 用法：bash scripts/backup.sh
# ============================================================
set -euo pipefail

# 切到项目根目录（脚本在 scripts/ 下）
cd "$(dirname "$0")/.."

BACKUP_DIR="backups"
KEEP_DAYS=7
STAMP=$(date +%F_%H%M%S)

mkdir -p "$BACKUP_DIR"

# 读取 .env 里的数据库账号密码（不打印到终端）
if [ ! -f .env ]; then
  echo "[错误] 找不到 .env，请先复制 .env.example 并填写"
  exit 1
fi
set -a
# shellcheck disable=SC1091
. ./.env
set +a

DB_NAME="${DB_NAME:-pms}"
DB_USERNAME="${DB_USERNAME:-pms_dev}"
DB_PASSWORD="${DB_PASSWORD:?[错误] .env 里没有 DB_PASSWORD}"

echo "[1/3] 备份数据库 ${DB_NAME} ..."
# MYSQL_PWD 传密码，避免命令行明文与 "Using a password" 警告
docker compose exec -T -e MYSQL_PWD="$DB_PASSWORD" mysql \
  mysqldump -u"$DB_USERNAME" \
  --single-transaction --routines --triggers --no-tablespaces \
  --default-character-set=utf8mb4 "$DB_NAME" \
  | gzip > "${BACKUP_DIR}/db_${STAMP}.sql.gz"

echo "[2/3] 打包上传目录 ..."
# 应用容器里上传目录固定为 /app/uploads（compose 中挂载了数据卷）
docker compose exec -T app tar -czf - -C /app uploads \
  > "${BACKUP_DIR}/uploads_${STAMP}.tar.gz"

echo "[3/3] 清理 ${KEEP_DAYS} 天前的备份 ..."
find "$BACKUP_DIR" -maxdepth 1 -type f -name '*.gz' -mtime +"$KEEP_DAYS" -delete

echo "[完成] 备份文件："
ls -lh "${BACKUP_DIR}" | tail -n +2

# ------------------------------------------------------------
# 定时任务（每天凌晨 2:00 执行，日志写到 backups/backup.log）
#
# 1) 给脚本执行权限：
#      chmod +x scripts/backup.sh
# 2) 编辑 crontab：
#      crontab -e
# 3) 在文件末尾加一行（把 /opt/pms 换成你的实际路径）：
#      0 2 * * * cd /opt/pms && /bin/bash scripts/backup.sh >> /opt/pms/backups/backup.log 2>&1
# 4) 保存退出（nano 按 Ctrl+O 回车，再 Ctrl+X）
# 5) 查看是否生效：
#      crontab -l
# 6) 手动试跑一次，确认没有报错：
#      bash scripts/backup.sh
# ------------------------------------------------------------
