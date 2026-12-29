# 航院集市

校园闲置交易与社区互动平台，包含 Spring Boot 服务端、原生微信小程序和本地 Vue 管理后台。

## 代码结构

- `campus-market-server/`：Java 17、Spring Boot 3.2.5、MyBatis-Plus、MySQL 8；`src/main/resources/static/admin/` 为管理后台静态页，访问 `/admin/`。
- `campus-market-miniprogram/`：原生微信小程序（JavaScript、WXML、WXSS）。
- `sql/schema.sql`：完整建表与基础字典；`sql/migration_20261228_content_review.sql`：已有旧库升级到内容人工复核队列使用的迁移脚本。
- `tools/`：Node.js 接口回归脚本、测试数据辅助脚本与实体/Mapper 生成脚本。
- `PROGRESS.md`（不在本仓库）：开发过程与阶段记录。

## 本地运行

1. 准备 JDK 17、Maven 和 MySQL 8，创建数据库并执行 `sql/schema.sql`。已有旧库如缺少 `review_status` 字段，再执行一次迁移脚本。
2. 服务端配置见 `campus-market-server/src/main/resources/application.yml`。仓库只保留本地占位值，请通过环境变量注入真实配置：`CAMPUS_DB_URL`、`CAMPUS_DB_USER`、`CAMPUS_DB_PASSWORD`、`CAMPUS_JWT_SECRET`，以及可选的 `CAMPUS_PORT`、`CAMPUS_UPLOAD_DIR`。默认使用本地文件存储，无需启动 MinIO。
3. 首次使用请在数据库中初始化管理员账号与角色；`schema.sql` 只提供账号占位，不包含可直接使用的密码。
4. 启动服务端：

   ```powershell
   cd campus-market-server
   mvn spring-boot:run
   ```

   管理后台地址：`http://127.0.0.1:8090/admin/`。
5. 微信开发者工具导入 `campus-market-miniprogram/`。代码仓库中的后端地址默认是 `http://127.0.0.1:8090`；手机真机预览时，在项目根目录执行 `node tools/set-lan-ip.mjs` 生成电脑的局域网地址，并按微信开发者工具提示关闭本地合法域名校验。
6. 回归脚本位于 `tools/test-*.mjs`，需要先启动服务端并准备对应测试账号。脚本的测试账号密码通过环境变量提供：`CAMPUS_TEST_PASSWORD`、`CAMPUS_ADMIN_PASSWORD`。管理员账号为数据库中的管理员手机号，脚本注释说明了各套件的前置条件。

## 版本管理说明

构建产物（`target/`）、运行日志、本机数据库备份、微信开发者个人配置和本地环境变量均不纳入版本管理。请勿把真实数据库口令、JWT 密钥或访问令牌提交到仓库。
