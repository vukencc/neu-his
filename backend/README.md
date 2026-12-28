# AI 导诊服务

Java 17、Spring Boot 3.5、MyBatis。默认使用 MySQL 8.4。以下命令从 `backend/` 执行，所有诊疗信息均为虚构教学样例。

## 数据库连接

先按[初始化步骤](../docs/schedule.md#mysql-初始化)建库或连接已有的同结构数据库。日常启动只运行[只读检查](src/main/resources/db/verify.sql)，不会创建表、重导种子数据或重置余号。数据库未就绪时，先查连接、口令、库名和表权限。

| 环境变量 | 默认值 | 用途 |
| --- | --- | --- |
| `DB_URL` | `jdbc:mysql://127.0.0.1:3306/neu_his` | MySQL JDBC 地址，本机以外的部署请配置可信 TLS 连接 |
| `DB_USERNAME` | `neu_his` | 运行账号，权限见数据字典 |
| `DB_PASSWORD` | 无 | 运行账号口令，仅在后端进程提供 |

可通过 IDE 运行配置或本机私有配置文件提供凭据。下面的 Bash 示例在子进程内读取口令，终端不回显输入，也不会将口令写入命令历史。

## 三端共用的模型配置

运行 `python3 scripts/configure_ai.py` 选择 `local`、`cloud` 或 `reset`。脚本把配置写到当前用户的 `~/.config/neu-his/model.properties`，输入密钥时不回显。只在后端主机执行，使用运行 Java 的同一系统账号。也可通过环境变量一次提供 `HIS_AI_MODE`、`HIS_AI_BASE_URL`、`HIS_AI_MODEL` 和 `HIS_AI_API_KEY`。注意避免环境变量和配置文件混用。详见[配置顺序与接入要求](../docs/model.md)。

配置由 [ModelSettings](src/main/java/org/openhis/triage/model/ModelSettings.java) 在启动时校验。切换前先核对未完成的挂号，重启会使旧会话失效。模型配置不进入 MySQL 或导诊响应。Web 与微信小程序只需连接同一后端。

## 本机演示

1. 本地模式按[模型说明](../docs/model.md)启动推理服务，云端模式确认已配置支持 JSON Schema 和原生 `tool_calls` 的兼容接口。
2. 构建后启动服务。已通过环境变量提供口令时，可直接运行代码块中的 `java` 命令。

```bash
mvn -B verify
(
  read -r -s -p "MySQL password: " DB_PASSWORD
  echo
  export DB_PASSWORD
  java -Dserver.address=127.0.0.1 -jar target/his-service.jar
)
```

3. 另开终端，进入 `backend/`，执行 `python3 scripts/smoke.py` 验证服务启动、公开目录及默认访问限制。接着按[前端指南](../frontend/README.md)启动页面。
4. 如需在独立教学库中检查模型、确认和扣号，运行 `python3 scripts/triage_smoke.py`。脚本实际创建一条模拟预约，占用一个教学名额。运行期间请避免其他人并发操作同一号源。该记录会持久保存，验收建议使用单独的库。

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

## 运行与测试隔离

正常启动无需指定 profile，原有 `mysql` 和 `mysql,redis` 启动方式可继续使用。额外启用 `redis` 时仅缓存公开科室目录，缓存有效期 300 秒。会话、问询、排班和挂号不存入 Redis。

H2 依赖只在测试类路径上。[测试配置](src/test/resources/application-test.yml)加载共享的建表和种子脚本，各测试类分别指定独立的内存库。直接运行 `mvn -B verify` 无需启动 MySQL。不要把清表的测试用例指向运行库。应用 JAR 不包含 H2 驱动和测试配置。

## 复测

在本机模型已启动时运行 `HIS_AI_LIVE=true mvn -B verify` 包含真实模型测试。运行 `python3 scripts/test_configure_ai.py` 验证配置向导。普通构建使用本地 HTTP 测试服务和模型替身验证错误、参数及事务，跳过依赖权重的测试。[联调记录](../docs/verification.md)区分了各项检查的环境与范围。
