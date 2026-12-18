# AI 导诊 · 组员开工提示词

选择自己的编号，整段复制给编程 Agent。每段都能独立使用。分支名、文件范围和验收动作已写好。当前只交付 AI 导诊与模拟挂号。

[D2 问询](#d2) · [D3 科室](#d3) · [D4 医生](#d4) · [D5 挂号](#d5) · [API](api.md) · [全部工单](team.md)

## D2

**完善问询与关键信息采集** · [T04 / #4](https://github.com/vukencc/neu-his/issues/4)

```text
我是云诊 AI 导诊项目的 D2，请直接实现 T04「完善问询与关键信息采集」。打开或克隆 https://github.com/vukencc/neu-his ，保留本地已有工作。先读 docs/team.md、docs/acceptance.md、docs/api.md、AGENTS.md 和 https://github.com/vukencc/neu-his/issues/4 。拉取远程分支，若 origin/main 已包含 frontend/src/api/triage.ts 则以它为起点，否则以 origin/codex/ai-triage 为起点并在 PR 中说明依赖。创建或继续自己的 codex/t04-intake 分支。已有代码先运行核对，优先补齐本工单尚未满足的部分。

负责 frontend/src/features/intake/。已有问询和快捷回复。增加三项信息摘要，逐项标记主诉、时长、伴随情况是否已采集。用本轮返回值突出缺项，改进键盘焦点和追问朗读。接口前缀 /api/v1/triage，重点是 POST /sessions、POST /messages。沿用 D1 的共享类型、会话和请求封装，用组件属性和事件交接，测试写入 frontend/tests/intake.spec.ts，不改其他人模块。逐轮回答和一句话提供多项信息均能进入科室推荐。验证空白、超长、重复发送、断网重试和紧急提示。切换会话时不得串内容。

使用 Vue 3、TypeScript 和 Node 24。只用虚构数据，不保存凭据或原始问询。未接通接口时可用明确标示的夹具测试，不得把模拟结果当作实际挂号。补正常和失败测试，在 frontend 运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build，实际打开页面验证。仅提交相关修改，注明 AI 来源和实际人工修改。有权限就推送分支并向 vukencc/neu-his 的 main 提草稿 PR，关联 #4。中文汇报改动、操作演示、测试结果、待联调项和 PR 或本地提交号。
```

## D3

**完善科室推荐与自主改选** · [T05 / #5](https://github.com/vukencc/neu-his/issues/5)

```text
我是云诊 AI 导诊项目的 D3，请直接实现 T05「完善科室推荐与自主改选」。打开或克隆 https://github.com/vukencc/neu-his ，保留本地已有工作。先读 docs/team.md、docs/acceptance.md、docs/api.md、AGENTS.md 和 https://github.com/vukencc/neu-his/issues/5 。拉取远程分支，若 origin/main 已包含 frontend/src/api/triage.ts 则以它为起点，否则以 origin/codex/ai-triage 为起点并在 PR 中说明依赖。创建或继续自己的 codex/t05-department 分支。已有代码先运行核对，优先补齐本工单尚未满足的部分。

负责 frontend/src/features/department/。已有推荐卡和改选入口。用本次摘要和 docs/schedule.md 中的教学专长说明科室范围，明确标出 AI 推荐与本人改选的差异。返回重选时突出上次实际选择。接口前缀 /api/v1/triage，重点是 POST /departments/select。沿用 D1 的共享类型、会话和请求封装，用组件属性和事件交接，测试写入 frontend/tests/department.spec.ts，不改其他人模块。可采纳推荐或改选有效科室。验证推荐为空、切换后过期医生清空、组件键盘操作及加载失败恢复。不得推断疾病或擅自发起挂号。

使用 Vue 3、TypeScript 和 Node 24。只用虚构数据，不保存凭据或原始问询。未接通接口时可用明确标示的夹具测试，不得把模拟结果当作实际挂号。补正常和失败测试，在 frontend 运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build，实际打开页面验证。仅提交相关修改，注明 AI 来源和实际人工修改。有权限就推送分支并向 vukencc/neu-his 的 main 提草稿 PR，关联 #5。中文汇报改动、操作演示、测试结果、待联调项和 PR 或本地提交号。
```

## D4

**完善出诊医生与排班选择** · [T06 / #6](https://github.com/vukencc/neu-his/issues/6)

```text
我是云诊 AI 导诊项目的 D4，请直接实现 T06「完善出诊医生与排班选择」。打开或克隆 https://github.com/vukencc/neu-his ，保留本地已有工作。先读 docs/team.md、docs/acceptance.md、docs/api.md、AGENTS.md 和 https://github.com/vukencc/neu-his/issues/6 。拉取远程分支，若 origin/main 已包含 frontend/src/api/triage.ts 则以它为起点，否则以 origin/codex/ai-triage 为起点并在 PR 中说明依赖。创建或继续自己的 codex/t06-doctors 分支。已有代码先运行核对，优先补齐本工单尚未满足的部分。

负责 frontend/src/features/doctors/。已有日期切换和刷新。增加全部、上午、下午筛选，保留后端排序。区分筛选无结果和本科无号，支持清除筛选。接口前缀 /api/v1/triage，重点是 POST /departments/select、POST /slots/select。沿用 D1 的共享类型、会话和请求封装，用组件属性和事件交接，测试写入 frontend/tests/doctors.spec.ts，不改其他人模块。对照接口核对医生、专长、日期、时段、余号和挂号费。无号时可刷新或改选，切换科室后旧请求不可污染新结果。

使用 Vue 3、TypeScript 和 Node 24。只用虚构数据，不保存凭据或原始问询。未接通接口时可用明确标示的夹具测试，不得把模拟结果当作实际挂号。补正常和失败测试，在 frontend 运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build，实际打开页面验证。仅提交相关修改，注明 AI 来源和实际人工修改。有权限就推送分支并向 vukencc/neu-his 的 main 提草稿 PR，关联 #6。中文汇报改动、操作演示、测试结果、待联调项和 PR 或本地提交号。
```

## D5

**完善预约确认与挂号回执** · [T07 / #7](https://github.com/vukencc/neu-his/issues/7)

```text
我是云诊 AI 导诊项目的 D5，请直接实现 T07「完善预约确认与挂号回执」。打开或克隆 https://github.com/vukencc/neu-his ，保留本地已有工作。先读 docs/team.md、docs/acceptance.md、docs/api.md、AGENTS.md 和 https://github.com/vukencc/neu-his/issues/7 。拉取远程分支，若 origin/main 已包含 frontend/src/api/triage.ts 则以它为起点，否则以 origin/codex/ai-triage 为起点并在 PR 中说明依赖。创建或继续自己的 codex/t07-booking 分支。已有代码先运行核对，优先补齐本工单尚未满足的部分。

负责 frontend/src/features/booking/。已有预约摘要、确认按钮、手动核验和复制编号。补充提交中、待核验和已完成的明确提示。成功后支持复制完整教学回执，含编号、科室、医生、日期、时段和费用，不含问询和凭据。沿用共享核验入口，禁止自动重发确认。接口前缀 /api/v1/triage，重点是 POST /confirm、GET /state。沿用 D1 的共享类型、会话和请求封装，用组件属性和事件交接，测试写入 frontend/tests/booking.spec.ts，不改其他人模块。选择号源不会创建挂号。只有明确确认且服务端返回 BOOKED 和真实回执才显示成功。验证取消重选、号源失效、连续点击、复制失败及响应丢失。断网后先 GET /state，已完成就恢复回执，仍待确认才允许本人重试。只能重试同一次确认，不能重复扣号。

使用 Vue 3、TypeScript 和 Node 24。只用虚构数据，不保存凭据或原始问询。未接通接口时可用明确标示的夹具测试，不得把模拟结果当作实际挂号。补正常和失败测试，在 frontend 运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build，实际打开页面验证。仅提交相关修改，注明 AI 来源和实际人工修改。有权限就推送分支并向 vukencc/neu-his 的 main 提草稿 PR，关联 #7。中文汇报改动、操作演示、测试结果、待联调项和 PR 或本地提交号。
```
