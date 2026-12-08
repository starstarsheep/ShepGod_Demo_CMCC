# 雪羊直播 · Live Platform

基于 **Spring Boot 4 + WebRTC（WHIP/WHEP）** 的在线直播互动平台，包含浏览器推流播放、实时弹幕、弹幕分级治理与后台管理，可在单台 Linux 服务器上部署运行。

## 功能特性

- **直播媒体**：浏览器 WHIP 推流，WHEP 低延迟播放，HLS 兼容播放；MediaMTX 承载媒体流，Node.js 媒体适配层负责信令代理与播放列表重写
- **实时互动**：WebSocket 弹幕、Redis Pub/Sub 多实例广播、在线人数统计、点赞
- **弹幕治理**：长度与空值校验 → 发送节奏限制 → 敏感词分级 → 质量评分 → 房间密度与过载保护 → 人工复核；可选接入大模型语义审核
- **账号与权限**：手机号注册、JWT 无状态认证、令牌吊销、USER / STREAMER / ADMIN 角色控制
- **后台管理**：用户、直播间、敏感词、待审弹幕、审计日志与数据统计
- **安全与运维**：参数校验、登录失败锁定、审计留痕、数据保留策略、Actuator 健康检查

## 技术栈

| 层次 | 技术 |
| --- | --- |
| 后端 | Java 25、Spring Boot 4.2.0、Spring Security 7、MyBatis-Plus 3.5.19、JJWT 0.13、springdoc-openapi |
| 数据 | MySQL 8.0+、Redis 6.0+ |
| 实时通信 | Spring WebSocket、Redis Pub/Sub、Lua 脚本限流 |
| 媒体 | MediaMTX、WebRTC（WHIP/WHEP）、HLS（fMP4）、Node.js 适配层 |
| 前端 | 原生 HTML / CSS / JavaScript、hls.js（无构建工具） |
| 部署 | systemd、Nginx、Linux |

## 目录结构

```
.
└── server
    ├── demo                     Spring Boot 后端工程
    │   ├── pom.xml
    │   └── src/main
    │       ├── java/cn/edu/ljcul/live
    │       └── resources
    │           ├── application.yml
    │           └── db/schema.sql
    ├── web                      原生前端静态站点
    │   ├── index.html
    │   ├── app.js
    │   ├── styles.css
    │   ├── config.js
    │   └── serve.mjs            本地静态服务
    ├── deploy                   媒体服务配置
    │   ├── media-adapter.mjs    WHIP/WHEP 信令代理与 HLS 重写
    │   ├── mediamtx.yml         MediaMTX 配置
    │   └── srs.conf             早期 SRS 方案留存，当前不启用
    └── docs
        ├── 技术文档.md
        └── 部署文档.md
```

## 快速开始

### 环境要求

- JDK 25、Maven 3.9+
- MySQL 8.0+、Redis 6.0+
- Node.js 18+
- MediaMTX 1.x（需要浏览器推流/播放时）

### 1. 初始化数据库

```bash
mysql -h 127.0.0.1 -u root -p < server/demo/src/main/resources/db/schema.sql
```

### 2. 配置环境变量

后端配置全部通过环境变量注入，`application.yml` 中不含任何默认口令。**必填**项：

```ini
MYSQL_HOST=127.0.0.1
MYSQL_PORT=3306
MYSQL_DB=live_platform
MYSQL_USER=live_user
MYSQL_PASSWORD=change-me
REDIS_HOST=127.0.0.1
REDIS_PORT=6379
REDIS_PASSWORD=
LIVE_JWT_SECRET=please-change-to-a-random-secret-at-least-32-bytes
HLS_PLAY_BASE=https://your-domain/hls
ADMIN_USERNAME=admin
ADMIN_INITIAL_PASSWORD=please-replace-with-a-strong-password
```

> `LIVE_JWT_SECRET` 至少 32 字节；`ADMIN_INITIAL_PASSWORD` 至少 12 位且同时包含字母和数字，首次启动时据此创建管理员，登录后请立即修改。

### 3. 构建并启动后端

```bash
mvn -f server/demo/pom.xml clean package -DskipTests
java -jar server/demo/target/live-platform-server-1.0.0.jar
```

默认监听 `127.0.0.1:8080`，健康检查：`GET /actuator/health`。

### 4. 启动前端静态站点

```bash
node server/web/serve.mjs
```

### 5. 启动媒体服务（可选）

```bash
node server/deploy/media-adapter.mjs
mediamtx server/deploy/mediamtx.yml
```

## 文档

- [技术文档](server/docs/技术文档.md)：架构、模块、数据库、接口与核心流程
- [部署文档](server/docs/部署文档.md)：生产部署、Nginx、systemd、环境变量与排障

部署前请阅读部署文档 **12.1 开源版脱敏与占位符说明**：示例中的 IP、令牌与口令均为占位值，必须替换为实际值。

## 许可证

本项目基于 [MIT License](LICENSE) 开源。
