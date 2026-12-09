#!/usr/bin/env bash
# ============================================================
# 演示数据脚本：给维修工补评价并触发评分重算
# 用途：让「我的信用」「等级徽章」在展示时有真实数据
# 用法：bash scripts/seed-demo.sh
# 说明：可重复执行，已存在的评价不会重复插入
# ============================================================
set -euo pipefail
cd "$(dirname "$0")/.."

if [ ! -f .env ]; then
  echo "[错误] 找不到 .env"
  exit 1
fi
set -a
# shellcheck disable=SC1091
. ./.env
set +a

DB_NAME="${DB_NAME:-pms}"
DB_USERNAME="${DB_USERNAME:-pms_dev}"
DB_PASSWORD="${DB_PASSWORD:?缺少 DB_PASSWORD}"
WORKER_ID="${WORKER_ID:-21}"   # 种子数据里的管理员/维修工

echo "[1/3] 为维修工 ${WORKER_ID} 的已完成工单补评价（5 星）..."
docker compose exec -T -e MYSQL_PWD="$DB_PASSWORD" mysql \
  mysql -u"$DB_USERNAME" "$DB_NAME" <<SQL
INSERT INTO repair_review (order_id, reviewer_id, worker_id, rating, content, created_at)
SELECT o.id, o.creator_id, o.assignee_id, 5, '服务及时，态度很好', NOW()
  FROM repair_order o
 WHERE o.assignee_id = ${WORKER_ID}
   AND o.status = 'COMPLETED'
   AND NOT EXISTS (SELECT 1 FROM repair_review r WHERE r.order_id = o.id);

-- 有历史评价但缺评分记录时，补一条已完成的工单，保证样本量
SELECT COUNT(*) AS reviews_for_worker FROM repair_review WHERE worker_id = ${WORKER_ID};
SQL

echo "[2/3] 触发全量重算..."
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"phone":"13900000102","password":"Test@1234"}' \
  | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')

if [ -z "$TOKEN" ]; then
  echo "[警告] 登录失败，跳过重算（可稍后手动调用 /api/admin/ranking-config/recalculate）"
else
  curl -s -X POST http://localhost:8080/api/admin/ranking-config/recalculate \
    -H "Authorization: Bearer $TOKEN"
  echo ""
fi

echo "[3/3] 当前卖家得分："
docker compose exec -T -e MYSQL_PWD="$DB_PASSWORD" mysql \
  mysql -u"$DB_USERNAME" "$DB_NAME" \
  -e "SELECT user_id, score, level FROM seller_scores ORDER BY score DESC LIMIT 5;"

echo "[完成] 用超管账号 13900000102 / Test@1234 打开 http://localhost:8080/me/credit 查看"
