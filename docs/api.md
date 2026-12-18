# 门诊接口契约 v1

给 D2 至 D5 的联调基线 · [分工](team.md) · [需求及数据模型](requirements.md) · [验收矩阵](acceptance.md)

本页规定接口字段。分支只合入契约时，按示例开发，联调前检查 T02、T03、T08 的实现是否已在所用版本中。示例均为虚构数据。

## 通用约定

- 开发时访问同源 `/api/v1`，Vite 转发至本机 8080。请求和响应均为 UTF-8 JSON，字段用小驼峰。成功为 HTTP 200，查询直接返回对象或数组，业务动作成功返回 `{"ok":true}` 后刷新列表与详情。挂号成功直接返回 Visit。
- 登录后请求头用 `Authorization: Bearer <登录所得令牌>`，仅内存保存。服务端按账号查角色和范围。客户端不提交医生、科室、操作人、状态、价格或报告人作为授权依据。切换账号后清空旧数据和令牌。
- 金额以元计，数据库保留两位小数。前端合计建议先转分再求和；后端从收费行复核。ID 为正整数。日期用 YYYY-MM-DD，时间采用 ISO 本地日期时间。无数据时列表为 `[]`，未填字段可为 null。
- 400 参数错误，401 凭据无效或过期，403 身份或操作不允许，404 资源不存在或不可见，409 状态冲突、金额不符或库存不足，429 登录过频，5xx 服务异常。失败结构统一，例如：
  ```json
  {"code":"STATE_CONFLICT","message":"当前状态不允许此操作"}
  ```
  失败后保留输入并重新读取当前状态，不能用模拟响应覆盖真实错误。写入超时先核实结果，避免盲目重试。

## 登录与身份

| 方法和路径 | 输入与响应 |
| --- | --- |
| POST /api/v1/auth/login | `{"username":"doctor1","password":"<本机配置>"}` → `{token,user,expiresIn}`，有效期单位为秒 |
| GET /api/v1/auth/me | 返回当前 user，例如 `{"id":2,"username":"doctor1","displayName":"模拟林医生","role":"DOCTOR","departmentId":1}` |
| GET /api/v1/departments | 公开目录，返回 `[{"id":1,"name":"内科"}]` 等启用科室 |
| GET /api/v1/patients/{patientId} | 受权窗口、所接诊医生或患者本人读取脱敏摘要，含 id、chartNo、patientName、identityNo、phone |
| POST /api/v1/ai/drafts | 本次接诊医生传 `{"visitId":1,"sampleId":"cough"}` 或样例 sprain，返回 visitId、sampleId、source（id、title、text）和 draft（chiefComplaint、presentIllness）。仅预填，医生确认后再保存 |

## 业务查询

以下路径统一加 `/api/v1/clinic` 前缀。`{id}` 始终是本次挂号号，不能传 patientId、chartNo 或病历表主键。

| 岗位 | GET 路径 | 返回内容 |
| --- | --- | --- |
| D2 窗口 | /schedules | 当前午别可选排班数组。每项 id、doctorId、doctorName、departmentId、departmentName、level、fee、period（AM/PM）、remaining |
| D2 窗口 | /patients?q=模拟 | 患者索引数组，每项 id、chartNo、patientName。复诊使用 id |
| D2–D5 | /visits?q=M000001&page=1&size=20 | `{items:Visit[],total,waiting,seen}`，q 可省略，按姓名或病历号过滤，页码从 1 起，size 为 1–100。只查当前岗位可见记录 |
| D2–D5 | /visits/{id} | `{visit,record,orders,payments}`。病历正文仅本人接诊医生可读，其他角色 record 为 null。医技及药房仅见本岗位已缴项目和后续状态，窗口看不到检查结果 |
| D4、D5 医生开立 | /catalog?kind=EXAM | EXAM 检查、LAB 检验、DISPOSAL 处置、DRUG 药品。数组每项 id、code、name、spec、price、stock，医技无库存。前端按名称或编码筛选 |

同一患者 `patientId=1`、`chartNo=M000001` 有两次就诊。doctor1 查挂号 1 得病历 101，doctor2 查挂号 2 得病历 102，交叉读取应拒绝。挂号成功的 Visit 示例如下。

```json
{"id":4,"patientId":1,"chartNo":"M000001","patientName":"模拟小宁","doctorId":2,"doctorName":"模拟林医生","status":"WAITING","createdAt":"2026-12-18T10:05:00","fee":10.00}
```

- Record 含下表病历及确诊字段，字符串未填可空。
- Order 含 id、kind、itemId、name、quantity、amount、status、createdAt、result、remark、purpose、bodyPart、usage、dose、frequency、days。amount 已乘数量，按开立时间倒序。
- Payment 含 id、orderId、amount、kind、createdAt。CHARGE 为正，REFUND 为负，合计即净额。挂号费独立记录在 Visit.fee，不能再次混入待缴项。

## 窗口与门诊操作

挂号为 `POST /api/v1/clinic/visits`。初诊示例中的证件按 DEMO- 加 4 至 24 位字母或数字编写，电话用 1 开头的 11 位虚构数字。性别、生日和地址选填。复诊只传 patientId、scheduleId、settlementId、booklet。1 自费，2 医保演示。病历本另加 1 元，需选本次查询返回的排班。

```json
{"scheduleId":1,"patientId":null,"patientName":"模拟小林","identityNo":"DEMO-A0042","phone":"13900000042","gender":"女","birthDate":"2000-01-01","address":"模拟街道","settlementId":1,"booklet":false}
```

其余动作用 `POST /api/v1/clinic/visits/{id}/{动作}`。

| 功能与调用者 | 动作 | JSON 请求和前置条件 |
| --- | --- | --- |
| 06 医生 | accept | `{}`，本人 WAITING → ACTIVE |
| 07、10 医生 | record | `{"chiefComplaint":"模拟主诉","presentIllness":"模拟现病史","treatment":"","pastHistory":"","allergies":"","exam":"","initialDiagnosis":"模拟疾病甲","advice":""}`，接诊中，主诉必填。重开用详情 GET |
| 08、14 医生 | orders | 见下方开立示例。须先保存病历，开药前须人工确诊 |
| 03 窗口 | pay | `{"orderIds":[1,2],"amount":100.60}`，仅本次选中未缴行，逐项按实际 ID 传参；不允许重复 ID |
| 17、18 检查 | execute | `{"orderId":1}`，从本人科室已付队列核对后执行，操作人取自登录账号 |
| 19、11 检查 | report | `{"orderId":1,"result":"教学检查已完成"}`，仅已执行项目，门诊医生重新 GET 详情 |
| 13 医生 | diagnosis | `{"diagnosis":"模拟疾病甲","plan":"教学处置意见"}`，保存正式确诊和意见，AI 无权调用 |
| 25 药房 | dispense | `{"orderId":3}`，药费另行结算后发药 |
| 医生 | finish | `{}`，确诊且无待处理项目后结束，保留病历可查 |
| 02、04、26 条件分支 | cancel、refund、return | 窗口退号传 `{}`，窗口退费或药房退药传 `{"orderId":3}`。已接诊禁退号，已执行禁退款，已发药必须先退药 |

一次开立可提交多项，医技数量固定 1。每项独立生成订单，先检查后开药，窗口分别结算。每次提交前重新查详情，示例编号不可硬编码。

```json
{"kind":"EXAM","lines":[{"itemId":1,"quantity":1,"purpose":"教学核对","bodyPart":"模拟部位","remark":""},{"itemId":2,"quantity":1,"purpose":"模拟复核","bodyPart":"模拟部位","remark":""}]}
```

```json
{"kind":"DRUG","lines":[{"itemId":11,"quantity":2,"usage":"模拟用法","dose":"模拟用量","frequency":"教学频次","days":2,"remark":"仅为虚构样例"}]}
```

医技状态为 UNPAID → PAID → EXECUTED → REPORTED。药品状态为 UNPAID → PAID → DISPENSED → RETURNED。医技执行前、药品发放前或退药后方可转 REFUNDED。重复收费、重复执行和重复发药应返回冲突，流水和库存不再变化。
