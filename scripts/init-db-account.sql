-- ============================================================
-- 初始化专用数据库账号（用 root 执行一次即可）
-- 用法：
--   mysql -u root -p < scripts/init-db-account.sql
-- 说明：
--   1. 只建空库，表结构由 Flyway（V1__init.sql）负责，不要手工建表
--   2. 账号只授权 pms.*，不给全局权限
--   3. 密码是占位符：执行前改成你自己的强密码，并同步写到项目根目录 .env 的 DB_PASSWORD
-- ============================================================

CREATE DATABASE IF NOT EXISTS pms
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'pms_dev'@'localhost'
    IDENTIFIED BY 'ChangeMe_YourDevPassword';

ALTER USER 'pms_dev'@'localhost'
    IDENTIFIED BY 'ChangeMe_YourDevPassword';

GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, ALTER, INDEX, REFERENCES
    ON pms.* TO 'pms_dev'@'localhost';

FLUSH PRIVILEGES;

-- 验证
SELECT user, host FROM mysql.user WHERE user = 'pms_dev';
SHOW GRANTS FOR 'pms_dev'@'localhost';
