# AI 导诊接口规范 v1

本页是 D1–D5 共享的前后端契约。集成版本以 `codex/ai-triage` 为起点，合并后使用 main。所有医生、日期和号源以本次响应为准，以下编号只用于说明字段。

[OpenAPI 3.0.3](openapi.yaml) 可直接导入接口工具。另见[模型接入](model.md)、[排班与挂号](schedule.md)及[实际联调](verification.md)。

## 请求与会话

基础路径为 `/api/v1/triage`，发送 UTF-8 JSON。电脑和手机网页使用同源相对路径。[微信小程序](miniprogram.md)通过 `wx.request` 在该路径前加上 `config.js` 的 `apiOrigin`，方法、参数和回执格式完全相同。三个入口共享库存，每次新建页面均独立创建会话。

[模型模式和凭据](model.md)只在后端主机配置。两种模式沿用同一组路径、状态和错误码。模型 Base URL、模型名与密钥不属于客户端请求或响应，禁止传入导诊接口。

响应 token 只存于当前页面内存，此后请求须包含 `Authorization: Bearer <本次会话凭据>`。不要把 token 放入 URL、截图、持久存储、日志或小程序渲染数据。空闲 30 分钟、页面重载或卸载、后端进程重启后需要重开。GET /state 适用于当前页面内的结果核验，不提供通过流水号跨会话查询的入口。

挂号成功后，MySQL 同一事务保存回执并扣减余号。退出、清除会话或重启后端不会取消预约或补回余号。若确认响应丢失并且原会话已失效，请先由维护者核对数据库，避免直接新开会话重复挂号。

| 负责方 | 方法和相对路径 | 请求体 | 成功响应 |
| --- | --- | --- | --- |
| D2 | POST /sessions | `{}` | 200，`{token,state}`，模型发出第一问 |
| 共享 | GET /state | 无 | 200，当前 State。刷新当前界面、提交超时时先查询 |
| D2 | POST /messages | `{"revision":0,"text":"咳嗽3天，没有其他不适"}` | 200，继续 ASKING、进入 RECOMMENDED 或中止为 URGENT |
| D3 | POST /departments/select | `{"revision":1,"departmentId":1}` | 200，CHOOSING。可从推荐、医生或待确认环节重新选科，清空旧确认 |
| D4 | POST /slots/select | `{"revision":2,"slotId":12}` | 200，PENDING。返回本轮确认编号及号源摘要，不扣号 |
| D5 | POST /confirm | `{"revision":3,"confirmationId":"<上一步返回值>","confirmed":true}` | 200，BOOKED。用本次确认信息重试只返回同一回执 |
| 共享 | DELETE /sessions/current | 无 | 204，结束访问。已完成的挂号不撤销 |

除首个请求和 DELETE 外，成功响应均直接返回 State。另有公开目录 `GET /api/v1/departments`，返回启用的 Department 数组。表中 revision 仅对应一次提供全部信息的示例，前端必须回传上一次收到的值，不能本地猜测。

## State 字段

| 字段 | 数据类型 | 语义 |
| --- | --- | --- |
| revision | 整数 | 从 0 起，每次成功转移后更新，防止旧页面覆盖新选择 |
| phase、question | 字符串 | 当前阶段和下一句问询或提示。URGENT 和 BOOKED 为终态 |
| symptom、duration、extra | 字符串 | 主诉、时长、伴随信息。未知字段为空字符串，返回受控摘要 |
| recommended、department | Department 或 null | 模型推荐经过教学主诉范围核对，与患者实际选择分开保存。Department 包含整数 id 和字符串 name |
| departments、slots | 数组 | 有效科室和所选科室可约排班。按响应顺序显示，空列表不能继续选医生 |
| selected、confirmationId | Slot 或 null、字符串或 null | 待核对号源与一次确认编号。切换科室或重选号源后使用新值 |
| receipt | Receipt 或 null | 只有真实工具调用和事务成功后才有回执 |

Slot 示例。id 是唯一排班编号，同一医生在不同日期可有多个号源。fee 以元计，只作挂号信息展示。

```json
{"id":12,"departmentId":1,"doctorName":"模拟医生甲","title":"主治医师","specialty":"呼吸系统","date":"2026-12-19","period":"上午 08:30–10:00","remaining":8,"fee":15.00}
```

Receipt 示例。number 是挂号流水号，不能用确认编号或模型调用编号代替。

```json
{"number":"GH-示例编号","slotId":12,"doctorName":"模拟医生甲","departmentName":"内科","date":"2026-12-19","period":"上午 08:30–10:00","fee":15.00}
```

## 输入与异常

- 每条消息 1–200 字。建议用“咳嗽”“3天”“没有”逐轮演示。支持内科、外科、皮肤科、耳鼻喉科、眼科、口腔科的教学症状。时长支持“1.5天”“2.5小时”等正数，整数和小数部分各最多三位。无法识别的时长需补充，不将小数末尾当整数。仅用虚构信息，不输入姓名、联系方式或证件。遇到紧急提示停止普通挂号。
- 错误结构为 `{"code":"STALE_REVISION","message":"会话已变更，请刷新后重试"}`。400 表示输入无效，普通 401 需重开会话。若确认请求或结果核验期间收到 401，页面停止自动重连并提示先找维护者核对挂号，用户核对后才能明确重新开始。请保留当前页面，关闭或重载后内存中的提示也会清除。409 表示状态过期、确认不符或号源不可用，先 GET /state，再决定刷新或重选。429 表示暂时繁忙。
- 502 为模型格式或工具调用无效，503 为服务不可用，504 为推理超时。界面显示可恢复的错误。若确认请求响应丢失，先查当前会话，已 BOOKED 则展示原回执，仍 PENDING 才能重试同一确认。
- 工具只在服务端注册。前端不可指定工具名、医生姓名、金额或其他会话。模型须返回且仅返回一次 `book_appointment` 调用，参数限一个整数 slotId，必须与患者确认值一致。收到普通文本、错误参数或过期排班不能据此生成成功页面。
