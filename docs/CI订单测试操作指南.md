# 订单 API 的 GitHub Actions 实践

本次范围：手动触发 MySQL 初始化、真实登录、订单幂等和并发库存测试，保存报告。UI 和每日定时在这条链路稳定后接入。

## 文件与执行顺序

1. `.github/workflows/api-tests.yml`：GitHub 创建 Ubuntu runner 和 MySQL 8.0 service；健康检查完成后才进入步骤。
2. `sql/ci-init.sql`：在空数据库 javagoat_ci 中创建用户、商品和订单表。用户 ci_order 使用公开的临时 fixture 密码。用户与幂等键联合唯一约束用于防止重复订单。
3. `src/test/resources/application-ci.yml`：从 TEST_DB_URL、TEST_DB_USERNAME、TEST_DB_PASSWORD 读取数据库配置，关闭 Hibernate 自动改表，使用相对文件目录及随机管理端口。
4. `OrderTestProfileResolver`：通过 -Dtest.profile=ci 选择 ci；不传参数时仍用 local。
5. `LearningOrderTest`：在测试 JVM 内启动随机端口应用，真实登录后执行两条测试。测试自产商品数据，完成后清理。
6. 上传 Surefire 报告、业务 JSON 证据、MySQL 日志和已生成的 JaCoCo 数据。测试失败时仍执行归档步骤。

## 第一次在 GitHub 运行

1. 将项目和新增文件纳入自己的 Git 仓库。当前目录没有 Git 元数据。
2. 检查将要提交的文件；私有配置保留在被忽略的 .local 中，不提交本地数据库、运行日志和真实凭证。
3. 将工作流和测试代码推送到 GitHub 默认分支。workflow_dispatch 工作流需要出现在默认分支上，才便于在 Actions 页面手动触发。
4. 打开仓库 → Actions → Order API Tests → Run workflow → 选择分支并运行。
5. 查看 orders job：Initialize disposable database → Run order integration tests。
6. 预期 Tests run: 2, Failures: 0, Errors: 0, Skipped: 0。下载 order-api-evidence，查看 surefire-reports 和 test-evidence。

此工作流只使用一次性数据库的公开 fixture 账号，不需要个人数据库密码或生产 Secrets。数据库随 runner 清理。不要将 ci-init.sql 用于已有业务数据库。

## 本地对照命令

先为独立临时 MySQL 创建空的 javagoat_ci 库及应用用户，再执行 sql/ci-init.sql。设置以下变量，端口按临时实例填写：

```powershell
$env:TEST_DB_URL = 'jdbc:mysql://127.0.0.1:23306/javagoat_ci?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=UTF-8'
$env:TEST_DB_USERNAME = 'ci_app'
$env:TEST_DB_PASSWORD = 'ci_app_fixture'
$env:TEST_USERNAME = 'ci_order'
$env:TEST_PASSWORD = 'ci_order_fixture'
mvn -B '-DskipTests=false' '-Dtest.profile=ci' '-Dtest=LearningOrderTest' '-DfailIfNoTests=true' test jacoco:report
```

测试会自行启动应用，无需提前运行 JavaGoat。其他测试仍沿用各自配置，本次只选择 LearningOrderTest。首次运行可能下载 Maven 依赖。

## 失败时查看哪里

- 初始化 SQL 失败：查看 Initialize disposable database 及 MySQL 日志。
- 应用启动失败：查看 Surefire XML/txt 中的根异常和 active profile，应为 ci。
- 登录失败：核对 fixture 用户和 TEST_USERNAME / TEST_PASSWORD。
- 业务断言失败：查看 target/test-evidence 下的 JSON，包括并发请求结果和数据库库存。
- 测试失败时 Maven 不会继续执行 jacoco:report，JaCoCo HTML 可能缺席；以 Surefire 报告及已有 exec 为准。

## 后续验收

在独立练习分支临时修改一个断言，手动运行并确认 job 失败且 artifact 仍存在；恢复断言再运行确认通过。GitHub 实测结果应以真实 run 链接记录，本地演练不替代云端验证。
