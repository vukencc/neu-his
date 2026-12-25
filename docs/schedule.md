# D1 模拟排班与挂号

AI 导诊使用虚构科室、医生和排班。用户选定科室、医生和时段并确认后，服务端核验号源并生成模拟挂号回执。金额仅供展示。表中不保存真实患者资料、症状、对话文本或模型凭据。

- [建表脚本](../backend/src/main/resources/db/schema.sql)和[初始数据](../backend/src/main/resources/db/data.sql)按顺序导入专用空库。
- [ScheduleService](../backend/src/main/java/org/openhis/triage/schedule/ScheduleService.java)负责时段和确认规则。[ScheduleMapper](../backend/src/main/java/org/openhis/triage/schedule/ScheduleMapper.java)负责查询、行锁、原子扣号和回执写入。
- [ScheduleServiceTest](../backend/src/test/java/org/openhis/triage/schedule/ScheduleServiceTest.java)通过真实数据库事务测试排班与挂号。默认使用独立 H2 内存库。

## 初始数据

| 科室 ID | 科室 | 三位模拟医生的擅长方向 |
| --- | --- | --- |
| 1 | 内科 | 呼吸与咳嗽、消化与腹痛、心血管与血压 |
| 2 | 外科 | 普外与腹部不适、外伤与伤口、外伤与扭伤 |
| 3 | 皮肤科 | 湿疹与瘙痒、皮疹与痤疮、皮肤过敏 |
| 4 | 耳鼻喉科 | 鼻炎与鼻塞、咽喉与声音、耳鸣与听力 |
| 5 | 眼科 | 眼睛痒与干眼、视力与屈光、眼底与视觉 |
| 6 | 口腔科 | 牙体与牙痛、牙周与牙龈、口腔黏膜 |
| 99 | 停用科室 | 无医生、无排班，供过滤测试 |

每科三位医生依次对应下列班次。每人每天一个班次。

| 北京时间 | 职称 | 初始余号 | 展示金额（元） |
| --- | --- | ---: | ---: |
| 上午 08:30–10:00 | 主治医师 | 10 | 12.00 |
| 上午 10:30–12:00 | 副主任医师 | 8 | 22.00 |
| 下午 14:00–16:00 | 主任医师 | 6 | 30.00 |

首次导入按数据库当天及之后两天创建 54 个班次，共 432 个初始名额。每个启用科室有 9 个班次、72 个名额。当天已开始的班次即使仍有余号也不能预约。下午 14:00 及以后，未发生挂号或停诊时，每科可选明后两天共 6 班、48 个名额。

## 数据字典

四张表的所有字段均为非空。科室与医生、医生与排班、排班与挂号均为一对多关系。挂号另存科室外键和确认时的展示快照。

| 表 | 字段及类型 | 用途与约束 |
| --- | --- | --- |
| `department` | `id BIGINT`、`dept_code VARCHAR(64)` | 自增主键，科室编码唯一 |
| | `dept_name VARCHAR(64)`、`dept_type VARCHAR(64)` | 科室名和类别 |
| | `delmark TINYINT` | 1 启用，0 停用，默认 1 |
| `triage_doctor` | `id BIGINT`、`department_id BIGINT` | 医生主键，科室外键 |
| | `doctor_name VARCHAR(40)`、`job_title VARCHAR(40)`、`specialty VARCHAR(80)` | 模拟姓名、职称和擅长方向 |
| | `start_time TIME`、`end_time TIME` | 每日出诊起止时间，结束晚于开始 |
| | `capacity INT`、`fee DECIMAL(8,2)`、`enabled TINYINT` | 每班初始名额大于 0，展示金额非负，1 启用、0 停用 |
| `triage_slot` | `id BIGINT`、`doctor_id BIGINT`、`slot_date DATE` | 自增主键，医生外键，同一医生与日期组合唯一 |
| | `remaining INT`、`enabled TINYINT` | 实时余号不小于 0，1 开诊、0 当班停诊 |
| `triage_booking` | `receipt_no VARCHAR(40)` | 回执主键，使用 GH- 前缀和随机 UUID 的 32 位十六进制表示 |
| | `owner_key CHAR(36)`、`confirmation_id CHAR(36)` | 两列各自唯一。服务端会话内部标识和本次确认编号，均为规范 UUID |
| | `department_id BIGINT`、`slot_id BIGINT` | 科室和排班外键。服务端验证二者归属一致 |
| | `doctor_name VARCHAR(40)`、`department_name VARCHAR(64)` | 挂号时的医生和科室名称 |
| | `slot_date DATE`、`slot_period VARCHAR(40)`、`fee DECIMAL(8,2)` | 挂号时的日期、时段及展示金额，Java 使用 BigDecimal |
| | `created_at TIMESTAMP` | 默认记录数据库写入时间 |

## 排班查询与确认

1. 查询 `available(departmentId)` 时锁定启用科室行。科室不存在或已停用时返回空列表。服务端按 `Asia/Shanghai` 计算今天、明天和后天。逐日为启用医生补齐缺失的排班，保留已经扣除的名额和停诊状态。数据库时区与服务端不同时，首次查询也会补齐北京时间所需的日期。
2. 只选择启用科室、启用医生、开诊且余号大于 0 的班次。起始时刻必须严格晚于服务端当前时间。按日期、开始时间、排班 ID 升序返回。查询不会预占号源。过期排班保留在库内，避免影响历史回执。
3. 展示确认信息时，调用方在服务端保存所选班次快照 `Slot expected`。用户确认后，调用方从会话取出内部标识和该快照，校验确认编号归属，调用 `book(ownerKey, confirmationId, department, expected)`。服务先验证科室 ID 和 UUID，锁定科室，再按会话、确认编号、科室和排班 ID 精确查找历史回执。公开入口同时核对科室名称和号源快照。
4. 四项一致的重试直接返回原回执。即使余号已清零、科室已停用，或医生更名、费用变化，也不会再次扣号。首次挂号锁定排班后，复核启用状态和时间限制，并比对排班 ID、科室 ID、医生姓名、职称、擅长方向、日期、时段和金额。任一项变化均要求重新选择。余号可以变化，只要仍为正数即可执行 `remaining = remaining - 1`。成功更新一行后写入回执快照。
5. 扣号和写回执处于同一个 `READ_COMMITTED` 事务。同一科室的请求按科室行锁依次处理。跨科室并发由会话标识、确认编号两条独立唯一约束兜底。写入冲突或异常会回滚扣号。每个模拟会话最多成功挂号一次。

| 触发条件 | 服务错误 |
| --- | --- |
| 会话内部标识或确认编号格式无效 | `400 BAD_CONFIRMATION` |
| 确认信息与锁定的实时排班不符，或班次不存在、跨科室、停诊、已开始、超过后天或余号为零 | `409 SLOT_UNAVAILABLE` |
| 排班仍可用，但会话或确认编号已经关联其他挂号 | `409 BOOKING_CONFLICT` |

## MySQL 初始化

日常运行默认连接本机 MySQL 8.4 的 `neu_his`。各开发机使用各自的数据库。使用已有的四表库时先备份，核对表结构和运行账号权限，只需配置[后端连接](../backend/README.md#数据库连接)。不要重复导入，也不要让会清表的测试连接日常库。

首次部署时，在仓库根目录执行以下命令。使用有建库及授权权限的本机管理员登录，默认存储引擎为 InnoDB。

```sh
cd backend
mysql --default-character-set=utf8mb4 -u root -p
```

只在新库执行以下脚本。如建库、建表或导入报错，先停止并检查库名和已有数据。两条 `SOURCE` 是 MySQL 客户端命令，每行单独执行。

```sql
CREATE DATABASE neu_his CHARACTER SET utf8mb4;
USE neu_his;
SET SESSION time_zone = '+08:00';
SOURCE src/main/resources/db/schema.sql
SOURCE src/main/resources/db/data.sql
```

首次创建运行账号时妥善保存 MySQL 返回的随机口令，供后端的 `DB_PASSWORD` 使用。不要把管理员口令、运行口令或包含口令的终端输出提交到仓库。

```sql
CREATE USER 'neu_his'@'127.0.0.1' IDENTIFIED BY RANDOM PASSWORD;
GRANT SELECT, LOCK TABLES ON `neu\_his`.* TO 'neu_his'@'127.0.0.1';
GRANT INSERT, UPDATE ON neu_his.triage_slot TO 'neu_his'@'127.0.0.1';
GRANT INSERT ON neu_his.triage_booking TO 'neu_his'@'127.0.0.1';
```

以上使用 MySQL 8.4 默认的 `partial_revokes=OFF`，库级授权转义下划线。如果开启该选项，库名直接写作 `neu_his`。锁定科室和班次需要锁定读权限。运行账号无需建表、删表或删除业务记录。用运行账号连接时指定 `-h 127.0.0.1`。

每次应用启动只执行[只读检查](../backend/src/main/resources/db/verify.sql)，检查四表、关键列和锁定读权限。连接失败或缺表时启动失败。挂号写权限需要通过实际确认验证。Maven 测试使用独立 H2 内存库，从仓库根目录执行 `cd backend && mvn -B verify` 即可，不依赖 MySQL。

## 重启验收

在独立验收库首次启动前执行以下只读检查。预期科室 1 至 6 各有 3 位医生、9 班、72 个名额，科室 99 返回三个零，回执总数为 0。

```sql
SELECT p.id, p.dept_name, COUNT(DISTINCT d.id) AS doctors,
       COUNT(s.id) AS slots, COALESCE(SUM(s.remaining), 0) AS quota
FROM department p
LEFT JOIN triage_doctor d ON d.department_id = p.id
LEFT JOIN triage_slot s ON s.doctor_id = d.id
GROUP BY p.id, p.dept_name
ORDER BY p.id;
SELECT COUNT(*) AS bookings FROM triage_booking;
```

1. 按[后端指南](../backend/README.md#本机演示)启动模型和服务。执行 `python3 scripts/triage_smoke.py` 或在页面完成一次挂号，记录回执号和扣号前后余号。重复确认只返回同一张回执。
2. 用以下只读查询核对回执和关联班次。停止后端，重启 MySQL，再用原库启动后端并重查。验收期间避免其他人同时修改该班次。
3. 回执快照和该班次余号应保持一致。旧会话应返回 401。用新会话查同一科室，仍可约的班次应反映最新余号，满号班次应消失。跨日时可能补建新排班，应按原班次 ID 比对。

```sql
SELECT b.receipt_no, b.slot_id, b.department_name, b.doctor_name,
       b.slot_date, b.slot_period, b.fee, s.remaining
FROM triage_booking b JOIN triage_slot s ON s.id = b.slot_id
ORDER BY b.receipt_no;
```

查看[本轮四步联调与重启结果](verification.md)。如需恢复初始名额，另建独立验收库并调整后端连接，保留原库及其历史回执。

## 早期排班专项验收记录

2026 年 12 月 18 日在独立开发副本执行以下检查。覆盖范围为 SQL、排班服务、MyBatis 和数据库事务，不包含大模型或浏览器端交互。

| 环境 | 执行过程 | 实际结果 |
| --- | --- | --- |
| Java 17、H2 MySQL 兼容模式 | 运行 `ScheduleServiceTest`，另分别在 UTC、America/Los_Angeles、Asia/Shanghai 时区重跑 | 每次 11 项通过，0 失败、0 错误、0 跳过 |
| 本机 MySQL Community Server 8.4.13 | 临时数据目录，仅监听回环，时区 +08:00。使用 mysql 客户端在空库依次导入建表和初始数据脚本 | 4 表，6 个启用科室各 3 位医生、9 班和 72 个名额，停用科室无排班，初始挂号 0 条 |
| MySQL 8.4.13、Connector/J | 在临时副本中仅将测试配置切换为 mysql 并移除固定 H2 数据源，使用相同测试逻辑连接专用临时库 | 11 项通过，0 失败、0 错误、0 跳过。运行后已停止临时进程并移除测试库和凭据 |

两种数据库均验证了以下结果。

- 缺少后天的班次时首次查询会补齐，重复查询不重建已有排班。错科、满号、停诊、医生停用、时段已开始及超出日期范围的确认均被拒绝。
- 预览后、写入前调整医生姓名、职称、擅长方向、起止时间、日期或费用，原确认均失效且不扣号。仅余号从 10 降至 2 时可继续挂号，扣至 1 后再调价，已成功的确认仍可重取原回执。
- 8 名模拟用户同时抢最后 1 个名额，仅产生 1 条挂号，余号为 0。相同会话及确认并发重试 8 次，8 次取回相同回执。
- 同一会话跨科并发申请只成功 1 次，两个班次合计仅扣 1 个名额。复用其他会话已使用的确认编号时挂号失败，目标班次余号不变。

本文和排班代码由 Codex 辅助编写。上述记录来自自动化实测，人工复核尚未记录。
