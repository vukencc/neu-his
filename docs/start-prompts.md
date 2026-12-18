# 组员开工提示词

按分工复制一个完整代码块给能编辑本地文件、运行命令的 Agent。每段都能独立使用。只做本轮 P0，后续扩展等小组确认后另开分支。

[D2 挂号收费](#d2) · [D3 门诊病历](#d3) · [D4 检查](#d4) · [D5 处方发药](#d5) · [本地启动](../README.md#本地启动) · [第一次提 PR](first-pr.md)

没拿到仓库写权限也能在本地开发。需要提 PR 时可从自己的 fork 提交。请使用本人账号，保留个人 AI 使用与验证记录，切勿分享密钥或上传课程原件。

## D2

**挂号与两次结算** · [T04 / #4](https://github.com/vukencc/neu-his/issues/4)

```text
我是云诊 HIS 的 D2。请直接实现 T04。打开或克隆 https://github.com/vukencc/neu-his ，保留已有改动，从最新 main 新建 codex/t04-registration 分支。先读 docs/team.md、docs/acceptance.md、AGENTS.md 和 https://github.com/vukencc/neu-his/issues/4 。工单打不开就读 docs/issues.json 的 T04。

只做 Vue 3 + TypeScript 的 01 挂号、03 收费和接口适配。从 #/registration/01 开始，按科室、号别、排班筛选医生，显示号费，挂号后核对候诊。按本次挂号勾选待缴项，先收检查费、再收药费，核对剩余项目及合计。测试无号、部分勾选、重复点击和结算失败。

组件放在 frontend/src/features/registration/，接入对应菜单，尽量少改公共文件。沿用 D1 的接口与服务端校验。缺接口时用明确标注的本地模拟数据先做页面，列为待联调，真实请求失败时不可模拟成功。只用虚构数据，别提交凭据。在 frontend 用 Node 24 跑 npm ci、npm run dev，实际操作页面，补正常和失败测试，按 AGENTS.md 自查并运行 npm run build。注明 AI 来源和实际人工修改。仅提交本工单改动。有权限就推送分支并向 vukencc/neu-his 的 main 提草稿 PR，关联 #4。用中文给出启动方式、演示步骤、实际验证结果、待联调项和 PR 链接或本地提交号。
```

## D3

**接诊、病历与确诊** · [T05 / #5](https://github.com/vukencc/neu-his/issues/5)

```text
我是云诊 HIS 的 D3。请直接实现 T05。打开或克隆 https://github.com/vukencc/neu-his ，保留已有改动，从最新 main 新建 codex/t05-visit 分支。先读 docs/team.md、docs/acceptance.md、AGENTS.md 和 https://github.com/vukencc/neu-his/issues/5 。工单打不开就读 docs/issues.json 的 T05。

只做 Vue 3 + TypeScript 门诊主页面和接口适配。从 #/physician/06 开始，按本人队列统计、查询、分页接诊，07 保存病历，10 重开指定挂号，11 核对本次报告，13 由医生确认诊断并回查。切换同一患者两次挂号，验证病历和报告不混用。给 D4 检查、D5 处方和 AI 草稿确认预留独立入口。

组件放在 frontend/src/features/visit/，接入对应菜单，尽量少改公共文件。沿用 D1 的接口与服务端校验。缺接口时用明确标注的本地模拟数据先做页面，列为待联调，真实请求失败时不可模拟成功。只用虚构数据，别提交凭据。在 frontend 用 Node 24 跑 npm ci、npm run dev，实际操作页面，补正常和失败测试，按 AGENTS.md 自查并运行 npm run build。注明 AI 来源和实际人工修改。仅提交本工单改动。有权限就推送分支并向 vukencc/neu-his 的 main 提草稿 PR，关联 #5。用中文给出启动方式、演示步骤、实际验证结果、待联调项和 PR 链接或本地提交号。
```

## D4

**检查申请、执行与报告** · [T06 / #6](https://github.com/vukencc/neu-his/issues/6)

```text
我是云诊 HIS 的 D4。请直接实现 T06。打开或克隆 https://github.com/vukencc/neu-his ，保留已有改动，从最新 main 新建 codex/t06-exam 分支。先读 docs/team.md、docs/acceptance.md、AGENTS.md 和 https://github.com/vukencc/neu-his/issues/6 。工单打不开就读 docs/issues.json 的 T06。

用 Vue 3 + TypeScript 做 #/physician/08 独立检查申请组件和接口适配，保留 D3 的门诊主页面。按编码或名称多选项目，显示规格与价格，填写目的和部位，提交到收费窗口。从 #/check/17 核对候检人数并叫号，18 登记人员和科室并执行，19 回传本次检查报告。验证未付不能执行、未执行不能录结果。

组件放在 frontend/src/features/exam/，接入对应菜单，尽量少改公共文件。沿用 D1 的接口与服务端校验。缺接口时用明确标注的本地模拟数据先做页面，列为待联调，真实请求失败时不可模拟成功。只用虚构数据，别提交凭据。在 frontend 用 Node 24 跑 npm ci、npm run dev，实际操作页面，补正常和失败测试，按 AGENTS.md 自查并运行 npm run build。注明 AI 来源和实际人工修改。仅提交本工单改动。有权限就推送分支并向 vukencc/neu-his 的 main 提草稿 PR，关联 #6。用中文给出启动方式、演示步骤、实际验证结果、待联调项和 PR 链接或本地提交号。
```

## D5

**处方与药房发药** · [T07 / #7](https://github.com/vukencc/neu-his/issues/7)

```text
我是云诊 HIS 的 D5。请直接实现 T07。打开或克隆 https://github.com/vukencc/neu-his ，保留已有改动，从最新 main 新建 codex/t07-pharmacy 分支。先读 docs/team.md、docs/acceptance.md、AGENTS.md 和 https://github.com/vukencc/neu-his/issues/7 。工单打不开就读 docs/issues.json 的 T07。

用 Vue 3 + TypeScript 做 #/physician/14 独立处方组件和接口适配，保留 D3 的门诊主页面。检索增删药品，填写用法用量、频次、天数及嘱托，改数量重算金额，开立后进入收费。在 #/drugstore/25 按患者和状态筛选，核对已缴数量后发药。测试非法数量、提交失败、发药成功、未付及重复发药被拒。

组件放在 frontend/src/features/pharmacy/，接入对应菜单，尽量少改公共文件。沿用 D1 的接口与服务端校验。缺接口时用明确标注的本地模拟数据先做页面，列为待联调，真实请求失败时不可模拟成功。只用虚构数据，别提交凭据。在 frontend 用 Node 24 跑 npm ci、npm run dev，实际操作页面，补正常和失败测试，按 AGENTS.md 自查并运行 npm run build。注明 AI 来源和实际人工修改。仅提交本工单改动。有权限就推送分支并向 vukencc/neu-his 的 main 提草稿 PR，关联 #7。用中文给出启动方式、演示步骤、实际验证结果、待联调项和 PR 链接或本地提交号。
```
