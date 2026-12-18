# AI 导诊五人分工

本轮只有一条路径。D2 采集信息，D3 确定科室，D4 选出医生和班次，D5 完成明确确认和挂号结果展示。D1 提供贯穿四步的后端、会话、工具、数据和前端联调基座。保留已分配的工单编号，所有人只做下面五张有效工单。

[直接复制开工提示词](start-prompts.md) · [接口契约](api.md) · [逐步验收](acceptance.md)

| 人员 | 工单 | 主要文件 | 要交付和演示的内容 |
| --- | --- | --- | --- |
| D1 | [T01](https://github.com/vukencc/neu-his/issues/1) | backend/、frontend/src 的共享请求与会话、文档 | 四步状态管理、本机大模型、有效排班、Tool Calling 白名单、确认校验、并发扣号、事务回滚和可复现启动 |
| D2 | [T04](https://github.com/vukencc/neu-his/issues/4) | frontend/src/features/intake/ | 补齐问询体验和可访问性。复现逐轮输入、一次提供多项、缺项追问、错误后重试、紧急中止。只展示必要摘要 |
| D3 | [T05](https://github.com/vukencc/neu-his/issues/5) | frontend/src/features/department/ | 解释推荐依据，明确区分推荐科室和用户选择。完善改选、切换与无效推荐恢复，保证旧医生列表被清除 |
| D4 | [T06](https://github.com/vukencc/neu-his/issues/6) | frontend/src/features/doctors/ | 做好按日期、午别筛选和排班刷新。核对专长、可预约时段、余号和费用，保留模型排序，处理无号和请求乱序 |
| D5 | [T07](https://github.com/vukencc/neu-his/issues/7) | frontend/src/features/booking/ | 完善确认摘要、取消重选、防连击、提交中状态、回执和结果核验。断网后先查本次状态，只用原确认编号重试 |

各组件已有可运行起点时先对照验收找差距，无需平行重写。D2–D5 各自在 frontend/tests/ 下写自己模块的正常和失败测试。共享 API 需要变动时让 D1 先同步字段和示例，避免四个人同时维护不同版本的会话对象。

## 交接

1. D2 将主诉、时长、伴随情况交给 D3。服务端进入 RECOMMENDED 才可选科。
2. D3 以用户明确选定的 department 为准。D4 只展示该科室的 slots，不从历史记录补号。
3. D4 选中号源后读取服务端的 selected 和 confirmationId。D5 核对这些字段，点击确认前禁止调用挂号工具。
4. D5 依赖 D1 返回的 BOOKED 与 receipt。服务端负责授权、记录归属和事务。所有人用同一套虚构数据完成演示。

每人一个分支，标题保留工单号，PR 目标为 main。注明实际修改、AI 来源、验证方法和未联调项。不得提交会话令牌、密钥、患者原文、个人课程原件或个人交付包。
