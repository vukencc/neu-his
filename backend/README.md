# AI 导诊服务

Java 17、Spring Boot 3.5、MyBatis。默认在 H2 内存库运行，课程演示仅使用虚构输入。所有命令从 `backend/` 执行。

## 本机演示

1. 先按照[模型说明](../docs/model.md)启动本机推理服务。它需要支持 JSON Schema 和原生 `tool_calls`，默认只监听 `127.0.0.1:18089`。
2. 用以下命令构建并启动后端。

```sh
mvn -B verify
java -Dserver.address=127.0.0.1 -jar target/his-service.jar
```

3. 另开终端，进入 `backend/`，执行 `python3 scripts/smoke.py` 验证服务启动、公开目录及默认访问限制。接着按[前端指南](../frontend/README.md)启动页面。
4. 如需在独立教学库中检查模型、确认和扣号，运行 `python3 scripts/triage_smoke.py`。脚本实际创建一条模拟预约，占用一个教学名额。运行期间请避免其他人并发操作同一号源。要重置内存库，停止后重启后端。

默认端口为 8080。若设了 `SERVER_PORT`，请为验证脚本设置相同值并同步前端代理。健康接口 `GET /actuator/health` 检查基础服务，是否能发起问询以 `POST /api/v1/triage/sessions` 实际结果为准。模型离线不会返回假推荐或假回执。

## 从问询到挂号

| 代码 | 负责事项 |
| --- | --- |
| [TriageController](src/main/java/org/openhis/triage/TriageController.java) | 按方法和路径接收 JSON，拒绝额外字段、错误类型和重复键。浏览器不传姓名、费用或工具名 |
| [TriageSessions](src/main/java/org/openhis/triage/TriageSessions.java) | 随机 Bearer 凭据只在创建时返回，后端索引仅保存摘要。单机内存最多 512 个会话，空闲 30 分钟失效。按会话串行处理，同一会话只能产生一次挂号 |
| [Interview](src/main/java/org/openhis/triage/Interview.java) | 从虚构输入提取受支持的主诉、时长和伴随标签。紧急示例中止普通流程，不向模型发送原文 |
| [TriageService](src/main/java/org/openhis/triage/TriageService.java) | 校验阶段、版本、科室和号源。重选会替换确认编号，在明确确认前不调用预约工具 |
| [TriageModel](src/main/java/org/openhis/triage/model/TriageModel.java) | 用真实模型选择下一问、推荐科室并按专长排列有效号源。最终只允许单次 `book_appointment` 且参数与已确认的班次一致 |
| [ScheduleService](src/main/java/org/openhis/triage/schedule/ScheduleService.java) 和 [ScheduleMapper](src/main/java/org/openhis/triage/schedule/ScheduleMapper.java) | 生成缺失班次，过滤不可约号源。确认时锁定并复核排班和费用，在同一事务中扣号和写入回执 |

按[接口契约](../docs/api.md)或 [OpenAPI](../docs/openapi.yaml)联调。会话仅在当前页面有效。提交响应丢失时保留页面，先查状态再决定是否重试。删除会话只结束访问，已完成的预约仍在当前数据库。

## 可选数据库配置

需要 MySQL 8 时，先按[数据字典和初始化步骤](../docs/schedule.md)准备专用空库。进程环境中设置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`，执行 `java -Dserver.address=127.0.0.1 -jar target/his-service.jar --spring.profiles.active=mysql`。此配置不会自动导入数据。

已有 Redis 环境可额外启用 `mysql,redis`。只缓存公开科室目录，默认连接本机 6379，缓存有效期 300 秒。会话、症状、排班余量与确认结果均不进入 Redis。本地演示无需安装 MySQL 或 Redis。

## 复测

在本机模型已启动时运行 `HIS_AI_LIVE=true mvn -B verify` 包含真实模型测试。普通构建使用本地 HTTP 测试服务和模型替身验证错误、参数及事务，跳过依赖权重的测试。[联调记录](../docs/verification.md)区分了各项检查的环境与范围。
