# AI 导诊 · 组员开工提示词

选择自己的编号，整段复制给编程 Agent。每段都能独立使用。分支名、文件范围和验收动作已写好。当前只交付 AI 导诊与模拟挂号。

[D2 问询](#d2) · [D3 科室](#d3) · [D4 医生](#d4) · [D5 挂号](#d5) · [API](api.md) · [全部工单](team.md)

## D2

**完善问询与关键信息采集** · [T04 / #4](https://github.com/vukencc/neu-his/issues/4)

```text
我是云诊 AI 导诊项目的 D2，请直接实现 T04「完善问询与关键信息采集」。打开或克隆 https://github.com/vukencc/neu-his ，保留本地已有工作。先读 docs/team.md、docs/acceptance.md、docs/api.md、AGENTS.md 和 https://github.com/vukencc/neu-his/issues/4 。从最新 main 新建 codex/t04-intake。若 main 还没有导诊基座，先检查 origin/codex/ai-triage，从该分支开始联调并在 PR 中说明依赖。已有代码先运行核对，优先补齐本工单尚未满足的部分。

负责 frontend/src/features/intake/。接入会话与消息，展示当前追问和已采集的主诉、时长、伴随情况。完善多轮输入、快捷回复和无障碍体验。接口前缀 /api/v1/triage，重点是 POST /sessions、POST /messages。沿用 D1 的共享类型、会话和请求封装，独立组件与本模块测试为主，不改其他人模块。逐轮回答和一句话提供多项信息均能进入科室推荐。验证空白、超长、重复发送、断网重试和紧急提示。切换会话时不得串内容。

使用 Vue 3、TypeScript 和 Node 24。只用虚构数据，不保存凭据或原始问询。未接通接口时可用明确标示的夹具测试，不得把模拟结果当作实际挂号。补正常和失败测试，在 frontend 运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build，实际打开页面验证。仅提交相关修改，注明 AI 来源和实际人工修改。有权限就推送分支并向 vukencc/neu-his 的 main 提草稿 PR，关联 #4。中文汇报改动、操作演示、测试结果、待联调项和 PR 或本地提交号。
```

## D3

**完善科室推荐与自主改选** · [T05 / #5](https://github.com/vukencc/neu-his/issues/5)

```text
我是云诊 AI 导诊项目的 D3，请直接实现 T05「完善科室推荐与自主改选」。打开或克隆 https://github.com/vukencc/neu-his ，保留本地已有工作。先读 docs/team.md、docs/acceptance.md、docs/api.md、AGENTS.md 和 https://github.com/vukencc/neu-his/issues/5 。从最新 main 新建 codex/t05-department。若 main 还没有导诊基座，先检查 origin/codex/ai-triage，从该分支开始联调并在 PR 中说明依赖。已有代码先运行核对，优先补齐本工单尚未满足的部分。

负责 frontend/src/features/department/。用真实问询摘要和服务端科室目录展示 AI 建议，设计改选科室与选择反馈。接口前缀 /api/v1/triage，重点是 POST /departments/select。沿用 D1 的共享类型、会话和请求封装，独立组件与本模块测试为主，不改其他人模块。可采纳推荐或改选有效科室。验证推荐为空、切换后过期医生清空、组件键盘操作及加载失败恢复。不得推断疾病或擅自发起挂号。

使用 Vue 3、TypeScript 和 Node 24。只用虚构数据，不保存凭据或原始问询。未接通接口时可用明确标示的夹具测试，不得把模拟结果当作实际挂号。补正常和失败测试，在 frontend 运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build，实际打开页面验证。仅提交相关修改，注明 AI 来源和实际人工修改。有权限就推送分支并向 vukencc/neu-his 的 main 提草稿 PR，关联 #5。中文汇报改动、操作演示、测试结果、待联调项和 PR 或本地提交号。
```

## D4

**完善出诊医生与排班选择** · [T06 / #6](https://github.com/vukencc/neu-his/issues/6)

```text
我是云诊 AI 导诊项目的 D4，请直接实现 T06「完善出诊医生与排班选择」。打开或克隆 https://github.com/vukencc/neu-his ，保留本地已有工作。先读 docs/team.md、docs/acceptance.md、docs/api.md、AGENTS.md 和 https://github.com/vukencc/neu-his/issues/6 。从最新 main 新建 codex/t06-doctors。若 main 还没有导诊基座，先检查 origin/codex/ai-triage，从该分支开始联调并在 PR 中说明依赖。已有代码先运行核对，优先补齐本工单尚未满足的部分。

负责 frontend/src/features/doctors/。按模型推荐顺序呈现有效医生和排班，按日期、午别筛选，完善无号、刷新和失效处理。接口前缀 /api/v1/triage，重点是 POST /departments/select、POST /slots/select。沿用 D1 的共享类型、会话和请求封装，独立组件与本模块测试为主，不改其他人模块。对照接口核对医生、专长、日期、时段、余号和挂号费。无号时可刷新或改选，切换科室后旧请求不可污染新结果。

使用 Vue 3、TypeScript 和 Node 24。只用虚构数据，不保存凭据或原始问询。未接通接口时可用明确标示的夹具测试，不得把模拟结果当作实际挂号。补正常和失败测试，在 frontend 运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build，实际打开页面验证。仅提交相关修改，注明 AI 来源和实际人工修改。有权限就推送分支并向 vukencc/neu-his 的 main 提草稿 PR，关联 #6。中文汇报改动、操作演示、测试结果、待联调项和 PR 或本地提交号。
```

## D5

**完善预约确认与挂号回执** · [T07 / #7](https://github.com/vukencc/neu-his/issues/7)

```text
我是云诊 AI 导诊项目的 D5，请直接实现 T07「完善预约确认与挂号回执」。打开或克隆 https://github.com/vukencc/neu-his ，保留本地已有工作。先读 docs/team.md、docs/acceptance.md、docs/api.md、AGENTS.md 和 https://github.com/vukencc/neu-his/issues/7 。从最新 main 新建 codex/t07-booking。若 main 还没有导诊基座，先检查 origin/codex/ai-triage，从该分支开始联调并在 PR 中说明依赖。已有代码先运行核对，优先补齐本工单尚未满足的部分。

负责 frontend/src/features/booking/。展示预约摘要，明确确认后请求服务端通过 Tool Calling 挂号。完善提交中防重复、网络中断后的结果核验和回执展示。接口前缀 /api/v1/triage，重点是 POST /confirm、GET /state。沿用 D1 的共享类型、会话和请求封装，独立组件与本模块测试为主，不改其他人模块。选择号源不会创建挂号。只有明确确认且服务端返回 BOOKED 和真实回执才显示成功。验证取消重选、号源失效、连续点击及响应丢失。只能重试同一次确认，不能重复扣号。

使用 Vue 3、TypeScript 和 Node 24。只用虚构数据，不保存凭据或原始问询。未接通接口时可用明确标示的夹具测试，不得把模拟结果当作实际挂号。补正常和失败测试，在 frontend 运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build，实际打开页面验证。仅提交相关修改，注明 AI 来源和实际人工修改。有权限就推送分支并向 vukencc/neu-his 的 main 提草稿 PR，关联 #7。中文汇报改动、操作演示、测试结果、待联调项和 PR 或本地提交号。
```
