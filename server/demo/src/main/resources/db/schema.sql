CREATE DATABASE IF NOT EXISTS `live_platform`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

USE `live_platform`;

SET NAMES utf8mb4;

-- admin_guard 为生成列唯一索引：role='ADMIN' 且未删除时恒为 1，
-- 其余行均为 NULL（MySQL 唯一索引允许多个 NULL），
-- 因此数据库层面硬性保证「有且仅有一个有效管理员」。
CREATE TABLE IF NOT EXISTS `sys_user` (
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    `username`    VARCHAR(64)     NOT NULL COMMENT '登录账号',
    `password`    VARCHAR(255)    NOT NULL COMMENT 'BCrypt 密码哈希',
    `nickname`    VARCHAR(64)     NOT NULL COMMENT '昵称',
    `phone`       VARCHAR(20)     DEFAULT NULL COMMENT '注册绑定的手机号',
    `avatar`      VARCHAR(255)    DEFAULT NULL COMMENT '头像URL',
    `role`        VARCHAR(20)     NOT NULL DEFAULT 'USER' COMMENT 'USER/STREAMER/ADMIN',
    `status`      TINYINT         NOT NULL DEFAULT 1 COMMENT '1正常 0禁用',
    `deleted`     TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除',
    `created_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `admin_guard` TINYINT GENERATED ALWAYS AS
        (CASE WHEN `role` = 'ADMIN' AND `deleted` = 0 THEN 1 ELSE NULL END) STORED
        COMMENT '唯一管理员约束（生成列，应用无需维护）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`),
    UNIQUE KEY `uk_phone` (`phone`),
    UNIQUE KEY `uk_single_admin` (`admin_guard`),
    KEY `idx_role_status` (`role`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户表';

CREATE TABLE IF NOT EXISTS `live_room` (
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '直播间ID',
    `room_no`      VARCHAR(32)     NOT NULL COMMENT '房间号',
    `title`        VARCHAR(128)    NOT NULL COMMENT '直播标题',
    `cover_url`    VARCHAR(255)    DEFAULT NULL COMMENT '封面图',
    `description`  VARCHAR(500)    DEFAULT NULL COMMENT '简介',
    `category`     VARCHAR(32)     NOT NULL DEFAULT '其他' COMMENT '分类',
    `streamer_id`  BIGINT UNSIGNED NOT NULL COMMENT '主播ID',
    `stream_key`   VARCHAR(64)     NOT NULL COMMENT '推流密钥',
    `play_url`     VARCHAR(255)    DEFAULT NULL COMMENT 'HLS 播放地址',
    `status`       VARCHAR(20)     NOT NULL DEFAULT 'OFFLINE' COMMENT 'OFFLINE/LIVE/CLOSED',
    `online_count` INT             NOT NULL DEFAULT 0 COMMENT '在线人数快照',
    `like_count`   BIGINT          NOT NULL DEFAULT 0 COMMENT '累计点赞',
    `view_count`   BIGINT          NOT NULL DEFAULT 0 COMMENT '累计观看',
    `start_time`   DATETIME        DEFAULT NULL COMMENT '开播时间',
    `end_time`     DATETIME        DEFAULT NULL COMMENT '关播时间',
    `deleted`      TINYINT         NOT NULL DEFAULT 0,
    `created_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_room_no` (`room_no`),
    KEY `idx_status_time` (`status`, `created_at`),
    KEY `idx_streamer` (`streamer_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '直播间表';

CREATE TABLE IF NOT EXISTS `danmaku` (
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `room_id`       BIGINT UNSIGNED NOT NULL COMMENT '直播间ID',
    `user_id`       BIGINT UNSIGNED NOT NULL COMMENT '发送者ID',
    `content`       VARCHAR(200)    NOT NULL COMMENT '过滤后正文',
    `raw_content`   VARCHAR(200)    DEFAULT NULL COMMENT '原始正文（审计留痕）',
    `color`         VARCHAR(16)     NOT NULL DEFAULT '#FFFFFF',
    `font_size`     TINYINT         NOT NULL DEFAULT 18 COMMENT '字号px',
    `mode`          TINYINT         NOT NULL DEFAULT 1 COMMENT '1滚动 2顶部 3底部',
    `status`        VARCHAR(20)     NOT NULL DEFAULT 'APPROVED' COMMENT 'APPROVED/PENDING/REJECTED/FILTERED',
    `folded`        TINYINT         NOT NULL DEFAULT 0 COMMENT '1=低质折叠，不进飘屏仅弱化展示',
    `quality_score` DECIMAL(5, 2)   DEFAULT NULL COMMENT '内容质量评分 0~100',
    `reject_reason` VARCHAR(128)    DEFAULT NULL,
    `sent_at`       DATETIME        NOT NULL COMMENT '发送时间',
    `created_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_room_time` (`room_id`, `sent_at`),
    KEY `idx_status` (`status`),
    KEY `idx_user` (`user_id`),
    KEY `idx_sent_at` (`sent_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '弹幕表';

-- room_id = 0 表示全局默认配置
CREATE TABLE IF NOT EXISTS `danmaku_config` (
    `id`                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `room_id`                 BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0=全局默认',
    `density_limit`           INT             NOT NULL DEFAULT 60 COMMENT '窗口内允许通过的最大弹幕数',
    `window_seconds`          INT             NOT NULL DEFAULT 10 COMMENT '密度统计窗口（秒）',
    `pace_interval_ms`        INT             NOT NULL DEFAULT 800 COMMENT '同一用户最小发送间隔（毫秒）',
    `overload_threshold`      INT             NOT NULL DEFAULT 90 COMMENT '窗口内发送尝试数上限（含被拒），达到后进入过载保护',
    `quality_threshold`       DECIMAL(5, 2)   NOT NULL DEFAULT 40.00 COMMENT '内容质量阈值（旧版单阈值，保留兼容）',
    `block_threshold`         DECIMAL(5, 2)   NOT NULL DEFAULT 20.00 COMMENT '拦截线：分数低于此线直接丢弃',
    `review_threshold`        DECIMAL(5, 2)   NOT NULL DEFAULT 45.00 COMMENT '复核线：低于此线转人工审核',
    `fold_threshold`          DECIMAL(5, 2)   NOT NULL DEFAULT 70.00 COMMENT '折叠线：低于此线弱化展示',
    `weight_ad`               INT             NOT NULL DEFAULT 40 COMMENT '广告/导流维度扣分',
    `weight_repeat`           INT             NOT NULL DEFAULT 20 COMMENT '重复/刷屏维度扣分',
    `weight_low_quality`      INT             NOT NULL DEFAULT 20 COMMENT '低质文本维度扣分',
    `weight_sensitive`        INT             NOT NULL DEFAULT 10 COMMENT '敏感词替换维度扣分',
    `enable_fold`             TINYINT         NOT NULL DEFAULT 1 COMMENT '低质折叠开关',
    `max_length`              INT             NOT NULL DEFAULT 60 COMMENT '单条最大长度',
    `low_quality_action`      VARCHAR(20)     NOT NULL DEFAULT 'REVIEW' COMMENT 'REVIEW/DROP',
    `enable_sensitive_filter` TINYINT         NOT NULL DEFAULT 1,
    `enable_manual_audit`     TINYINT         NOT NULL DEFAULT 0 COMMENT '先审后发',
    `ai_window_seconds`       INT             NOT NULL DEFAULT 10 COMMENT 'AI审核前准入窗口（秒），0=不限',
    `ai_window_limit`         INT             NOT NULL DEFAULT 30 COMMENT 'AI审核窗口内最多放行条数，0=不限',
    `realtime_ttl_seconds`    INT             NOT NULL DEFAULT 5 COMMENT '实时弹幕列表停留时长（秒），到期自动清除',
    `danmaku_retention_days`  INT             NOT NULL DEFAULT 7 COMMENT '弹幕保留天数，0=永久保留',
    `audit_retention_days`    INT             NOT NULL DEFAULT 30 COMMENT '审计日志保留天数，0=永久保留',
    `display_duration_ms`     INT             NOT NULL DEFAULT 8000 COMMENT '弹幕显示时长（毫秒）',
    `max_tracks`              INT             NOT NULL DEFAULT 12 COMMENT '最大轨道数',
    `opacity`                 DECIMAL(3, 2)   NOT NULL DEFAULT 0.85 COMMENT '不透明度',
    `font_size`               INT             NOT NULL DEFAULT 20 COMMENT '默认字号',
    `updated_by`              BIGINT UNSIGNED DEFAULT NULL,
    `created_at`              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_room` (`room_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '弹幕参数配置表';

-- 敏感词内容完全由管理后台维护，脚本不预置任何词条
CREATE TABLE IF NOT EXISTS `sensitive_word` (
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `word`        VARCHAR(64)     NOT NULL COMMENT '词条',
    `level`       VARCHAR(20)     NOT NULL DEFAULT 'BLOCK' COMMENT 'BLOCK/REVIEW/REPLACE',
    `replacement` VARCHAR(64)     DEFAULT NULL COMMENT '替换文本',
    `enabled`     TINYINT         NOT NULL DEFAULT 1,
    `created_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_word` (`word`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '敏感词表';

CREATE TABLE IF NOT EXISTS `like_record` (
    `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `room_id`    BIGINT UNSIGNED NOT NULL,
    `user_id`    BIGINT UNSIGNED NOT NULL,
    `amount`     INT             NOT NULL DEFAULT 1 COMMENT '本次点赞数',
    `created_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_room_time` (`room_id`, `created_at`),
    KEY `idx_user` (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '点赞记录表';

CREATE TABLE IF NOT EXISTS `audit_log` (
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `room_id`     BIGINT UNSIGNED DEFAULT NULL,
    `user_id`     BIGINT UNSIGNED DEFAULT NULL,
    `danmaku_id`  BIGINT UNSIGNED DEFAULT NULL,
    `action`      VARCHAR(32)     NOT NULL COMMENT 'PASS/PACE_DROP/SENSITIVE_BLOCK/...',
    `rule_value`  VARCHAR(64)     DEFAULT NULL COMMENT '触发时的参数快照',
    `reason`      VARCHAR(255)    DEFAULT NULL,
    `content`     VARCHAR(200)    DEFAULT NULL COMMENT '原始弹幕',
    `created_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_room_time` (`room_id`, `created_at`),
    KEY `idx_action` (`action`),
    KEY `idx_created` (`created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '弹幕治理审计日志';

-- 审核通过的弹幕不保存内容，仅按房间 + 日期累计数量，用于统计与趋势
CREATE TABLE IF NOT EXISTS `danmaku_daily_stat` (
    `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `room_id`        BIGINT UNSIGNED NOT NULL,
    `stat_date`      DATE            NOT NULL,
    `approved_count` BIGINT          NOT NULL DEFAULT 0,
    `created_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_room_date` (`room_id`, `stat_date`),
    KEY `idx_date` (`stat_date`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '弹幕通过数量日统计';

CREATE TABLE IF NOT EXISTS `room_visit` (
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `room_id`      BIGINT UNSIGNED NOT NULL,
    `user_id`      BIGINT UNSIGNED DEFAULT NULL,
    `join_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `leave_time`   DATETIME        DEFAULT NULL,
    `duration_sec` INT             DEFAULT 0,
    PRIMARY KEY (`id`),
    KEY `idx_room_time` (`room_id`, `join_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '观看记录表';

-- SQL 中不预置任何默认管理员账号/密码。
-- 首次启动后端时，若库中不存在 ADMIN，会读取环境变量：
--   ADMIN_USERNAME（默认 admin）
--   ADMIN_INITIAL_PASSWORD（必填，>= 12 位且同时包含字母和数字）
-- 创建后请立即调用 PUT /api/auth/password 修改密码。
-- 唯一性：uk_single_admin 生成列唯一索引 + 后端禁止提权/注册 ADMIN

-- 全局弹幕参数（治理引擎运行必需；房间级参数由管理端按需配置）
-- 幂等：INSERT IGNORE 依赖唯一键 uk_room，重复执行不会覆盖已调过的参数
INSERT IGNORE INTO `danmaku_config`
    (`room_id`, `density_limit`, `window_seconds`, `pace_interval_ms`, `overload_threshold`,
     `quality_threshold`, `max_length`, `low_quality_action`, `enable_sensitive_filter`,
     `enable_manual_audit`, `display_duration_ms`, `max_tracks`, `opacity`, `font_size`,
     `updated_by`, `created_at`, `updated_at`)
VALUES (0, 60, 10, 800, 90, 40.00, 60, 'REVIEW', 1, 0, 8000, 12, 0.85, 20,
        NULL, NOW(), NOW());

SELECT `id`, `room_id`, `density_limit`, `pace_interval_ms` FROM `danmaku_config` WHERE `room_id` = 0;

-- 附录 A：修改管理员密码
--   推荐直接调用 PUT /api/auth/password（改密后旧 token 自动失效）。
--   若需在数据库中重置：
--   1) 用 BCrypt（strength=10）生成新密码的哈希，例如用 Spring Security：
--      new BCryptPasswordEncoder(10).encode("你的新密码")
--   2) 执行（只会影响那一条唯一的 ADMIN）：
--      UPDATE `sys_user` SET `password` = '<新的 BCrypt 哈希>'
--      WHERE `role` = 'ADMIN' AND `deleted` = 0;
--
-- 附录 B：已有旧库升级（本次为空库可忽略）
--   ALTER TABLE `sys_user`
--     ADD COLUMN `phone` VARCHAR(20) DEFAULT NULL COMMENT '注册绑定的手机号' AFTER `nickname`,
--     ADD UNIQUE KEY `uk_phone` (`phone`),
--     ADD COLUMN `admin_guard` TINYINT GENERATED ALWAYS AS
--         (CASE WHEN `role`='ADMIN' AND `deleted`=0 THEN 1 ELSE NULL END) STORED,
--     ADD UNIQUE KEY `uk_single_admin` (`admin_guard`);
--
--   统计查询性能索引（已有库升级时执行）：
--   ALTER TABLE `danmaku` ADD INDEX `idx_sent_at` (`sent_at`);
--   ALTER TABLE `audit_log` ADD INDEX `idx_created` (`created_at`);
--
--   AI 审核前准入窗口（已有库升级时执行）：
--   ALTER TABLE `danmaku_config`
--     ADD COLUMN `ai_window_seconds` INT NOT NULL DEFAULT 10 COMMENT 'AI审核前准入窗口（秒），0=不限' AFTER `enable_manual_audit`,
--     ADD COLUMN `ai_window_limit` INT NOT NULL DEFAULT 30 COMMENT 'AI审核窗口内最多放行条数，0=不限' AFTER `ai_window_seconds`;
--
--   ⚠ 旧库若仍使用脚本预置的默认管理员密码，请升级后立即调用
--     PUT /api/auth/password 修改，避免默认凭据被利用。
