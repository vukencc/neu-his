# 云诊 AI 导诊 · D2–D5 开工提示词

点击自己的编号，复制对应代码块的全部内容，粘贴给编程 Agent 即可开工。每份提示词都能独立使用，四人可以从最新的 `main` 并行开发。

[D2 问询](#d2) · [D3 科室](#d3) · [D4 医生](#d4) · [D5 挂号](#d5)

[五人分工](team.md) · [接口规范](api.md) · [验收要求](acceptance.md)

## D2

**问询与信息采集** · [T04 / #4](https://github.com/vukencc/neu-his/issues/4)

```text
我是云诊 AI 导诊项目的 D2。请直接实现 T04「问询与信息采集」，工单 https://github.com/vukencc/neu-his/issues/4 。

打开或克隆 https://github.com/vukencc/neu-his 。核对远端，保护已有改动。若 origin 是 fork，请将官方仓库设为 upstream，执行 git fetch upstream --prune，并把下方命令中的 origin/main 换成 upstream/main。
执行 git fetch origin --prune，从最新 origin/main 用 git switch --no-track -c codex/t04-intake origin/main 创建任务分支。分支已存在则保留进度，同步最新主线后继续。不要直接改 main 或强推。

先读 AGENTS.md、docs/team.md、docs/acceptance.md 和 docs/api.md。基于现有 Vue 3 + TypeScript 代码，只做本工单。主改 frontend/src/features/intake/IntakeChat.vue，正常和异常测试写入 frontend/tests/intake.spec.ts。复用 frontend/src/App.vue 和 frontend/src/api/triage.ts 的会话与请求逻辑，不重复接接口或改动其他人的模块。接口前缀为 /api/v1/triage，涉及 POST /sessions、POST /messages。

沿用 send 事件和已有快捷回复，依据服务端 symptom、duration、extra 逐项显示主诉、时长和伴随情况的已填值或待补提示。不要用对话轮数推算进度。完善键盘焦点、追问朗读和防重复发送。

依次输入“咳嗽”“3天”“没有”，再新开会话一次输入“皮疹两天，无其他不适”。检查缺项追问、已填项不重复问、空白和超长输入、断网重试、紧急中止与会话隔离。

仅用虚构数据，不留存原始问询或凭据。使用 Node 24，在 frontend/ 依次运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build，并在桌面和窄屏验证。服务不可用时先用测试替身完成可验证部分，明确未联调项。

仅提交本任务改动，注明 AI 协助、实际人工修改及验证结果。有权限则推送任务分支，向 vukencc/neu-his 的 main 提草稿 PR，标题含 [T04]，关联 #4。中文汇报改动、验证结果、未完成项和 PR 链接或本地提交号。
```

## D3

**科室推荐与改选** · [T05 / #5](https://github.com/vukencc/neu-his/issues/5)

```text
我是云诊 AI 导诊项目的 D3。请直接实现 T05「科室推荐与改选」，工单 https://github.com/vukencc/neu-his/issues/5 。

打开或克隆 https://github.com/vukencc/neu-his 。核对远端，保护已有改动。若 origin 是 fork，请将官方仓库设为 upstream，执行 git fetch upstream --prune，并把下方命令中的 origin/main 换成 upstream/main。
执行 git fetch origin --prune，从最新 origin/main 用 git switch --no-track -c codex/t05-department origin/main 创建任务分支。分支已存在则保留进度，同步最新主线后继续。不要直接改 main 或强推。

先读 AGENTS.md、docs/team.md、docs/acceptance.md 和 docs/api.md。基于现有 Vue 3 + TypeScript 代码，只做本工单。主改 frontend/src/features/department/DepartmentChoice.vue，正常和异常测试写入 frontend/tests/department.spec.ts。复用 frontend/src/App.vue 和 frontend/src/api/triage.ts 的会话与请求逻辑，不重复接接口或改动其他人的模块。接口前缀为 /api/v1/triage，涉及 POST /departments/select。

结合本次问询摘要和 docs/schedule.md 的教学专长说明科室范围，区分 recommended 推荐科室和 department 实际选择。返回重选时标明上次选择，沿用 choose 事件，只允许选择 departments 中的有效科室。不要给出诊断或虚构模型理由。

验证采纳推荐、改选后返回、推荐缺失、键盘操作和加载失败重试。切换科室后不残留旧医生或确认信息，不触发挂号。

仅用虚构数据，不留存原始问询或凭据。使用 Node 24，在 frontend/ 依次运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build，并在桌面和窄屏验证。服务不可用时先用测试替身完成可验证部分，明确未联调项。

仅提交本任务改动，注明 AI 协助、实际人工修改及验证结果。有权限则推送任务分支，向 vukencc/neu-his 的 main 提草稿 PR，标题含 [T05]，关联 #5。中文汇报改动、验证结果、未完成项和 PR 链接或本地提交号。
```

## D4

**出诊医生与排班** · [T06 / #6](https://github.com/vukencc/neu-his/issues/6)

```text
我是云诊 AI 导诊项目的 D4。请直接实现 T06「出诊医生与排班」，工单 https://github.com/vukencc/neu-his/issues/6 。

打开或克隆 https://github.com/vukencc/neu-his 。核对远端，保护已有改动。若 origin 是 fork，请将官方仓库设为 upstream，执行 git fetch upstream --prune，并把下方命令中的 origin/main 换成 upstream/main。
执行 git fetch origin --prune，从最新 origin/main 用 git switch --no-track -c codex/t06-doctors origin/main 创建任务分支。分支已存在则保留进度，同步最新主线后继续。不要直接改 main 或强推。

先读 AGENTS.md、docs/team.md、docs/acceptance.md 和 docs/api.md。基于现有 Vue 3 + TypeScript 代码，只做本工单。主改 frontend/src/features/doctors/DoctorSchedule.vue，正常和异常测试写入 frontend/tests/doctors.spec.ts。复用 frontend/src/App.vue 和 frontend/src/api/triage.ts 的会话与请求逻辑，不重复接接口或改动其他人的模块。接口前缀为 /api/v1/triage，涉及 POST /departments/select、POST /slots/select。

在已有日期切换和刷新功能上增加“全部 / 上午 / 下午”筛选。根据当前科室 slots 的 date 和 period 筛选，保留服务端排序。区分当前筛选无结果和整科无号，分别支持清除筛选、刷新或改选科室。沿用 choose、refresh、back 事件。

检查医生、专长、日期、时段、余号和费用。覆盖切换日期、午别筛选、无号、过期、刷新及换科。旧结果不得串入新列表，选择班次只进入核对页，不提交挂号。

仅用虚构数据，不留存原始问询或凭据。使用 Node 24，在 frontend/ 依次运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build，并在桌面和窄屏验证。服务不可用时先用测试替身完成可验证部分，明确未联调项。

仅提交本任务改动，注明 AI 协助、实际人工修改及验证结果。有权限则推送任务分支，向 vukencc/neu-his 的 main 提草稿 PR，标题含 [T06]，关联 #6。中文汇报改动、验证结果、未完成项和 PR 链接或本地提交号。
```

## D5

**预约确认与回执** · [T07 / #7](https://github.com/vukencc/neu-his/issues/7)

```text
我是云诊 AI 导诊项目的 D5。请直接实现 T07「预约确认与回执」，工单 https://github.com/vukencc/neu-his/issues/7 。

打开或克隆 https://github.com/vukencc/neu-his 。核对远端，保护已有改动。若 origin 是 fork，请将官方仓库设为 upstream，执行 git fetch upstream --prune，并把下方命令中的 origin/main 换成 upstream/main。
执行 git fetch origin --prune，从最新 origin/main 用 git switch --no-track -c codex/t07-booking origin/main 创建任务分支。分支已存在则保留进度，同步最新主线后继续。不要直接改 main 或强推。

先读 AGENTS.md、docs/team.md、docs/acceptance.md 和 docs/api.md。基于现有 Vue 3 + TypeScript 代码，只做本工单。主改 frontend/src/features/booking/BookingReview.vue，正常和异常测试写入 frontend/tests/booking.spec.ts。复用 frontend/src/App.vue 和 frontend/src/api/triage.ts 的会话与请求逻辑，不重复接接口或改动其他人的模块。接口前缀为 /api/v1/triage，涉及 POST /confirm、GET /state。

完善提交中、待核验和已完成提示。沿用 App.vue 的 needsSync 与“核对最新状态”，不要仅凭 locked 判断待核验。用户明确确认才触发 confirm，防止连点。响应丢失先通过共享流程 GET /state，禁止自动重发。只有仍为 PENDING 才允许本人用原确认编号重试。

只在 BOOKED 且 receipt 有效时显示成功。可复制标明“教学模拟”的编号、科室、医生、日期、时段和费用，排除问询、令牌和确认编号。验证重选、号源失效、连点、中断后恢复同一回执及复制失败时手动选取。

仅用虚构数据，不留存原始问询或凭据。使用 Node 24，在 frontend/ 依次运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build，并在桌面和窄屏验证。服务不可用时先用测试替身完成可验证部分，明确未联调项。

仅提交本任务改动，注明 AI 协助、实际人工修改及验证结果。有权限则推送任务分支，向 vukencc/neu-his 的 main 提草稿 PR，标题含 [T07]，关联 #7。中文汇报改动、验证结果、未完成项和 PR 链接或本地提交号。
```
