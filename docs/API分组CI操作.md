# API 分组运行

将本次测试代码及 .github/workflows/api-tests.yml 提交并推送到 GitHub。工作流的手动触发入口需要先出现在默认分支。

在 Actions → Order API Tests → Run workflow 中，选择包含新代码的分支，并设置 suite：

| suite | 选择方式 | 预期 |
| --- | --- | --- |
| orders | -Dtest=LearningOrderTest | 2 条订单集成测试 |
| api | -Dgroups=api | 工单 5 条 + Webhook 3 条，共 8 条 |

API 测试通过 ci profile 使用临时数据库，在测试 JVM 内启动随机端口应用，并通过真实登录获取本次会话。不再需要 TEST_BASE_URL 或 TEST_SESSION_ID。旧版禁用测试使用 legacy 标签。

本次本地独立 MySQL 演练结果：Tests run: 8, Failures: 0, Errors: 0, Skipped: 0；BUILD SUCCESS。云端结果需以新运行日志为准。

选择 api 后检查 Run API group 的统计。下载 order-api-evidence，查看 Surefire 报告；该 artifact 名称沿用订单工作流的名称。两组不会在一次运行中同时执行，UI 不在此次范围内。

本地对照命令（先配置临时数据库和 TEST_DB_*、TEST_USERNAME、TEST_PASSWORD）：

```powershell
mvn -B '-DskipTests=false' '-Dtest.profile=ci' '-Dgroups=api' '-DfailIfNoTests=true' test jacoco:report
```
