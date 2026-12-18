# 贡献指南

1. 在 Issues 按开发者代号筛选任务，确认主责、依赖和功能号。外部贡献者可先 fork 仓库。
2. 在最新 main 上创建短分支，例如 `git switch -c feat/t04-window-registration`。一个分支只处理一项独立变更。不要直接推送 main。
3. 先根据 [验收矩阵](docs/acceptance.md) 写下可复现的验证步骤，再更新实现与测试。D1 维护跨模块契约，其余成员以接口样例并行开发。
4. 提交前执行下列检查。标题建议采用 `feat(registration): 支持按科室查询排班`。推送分支后创建 Draft PR，填写工单号、测试证据和数据影响。可用 `Closes #实际编号` 关联工单。
5. 需要继续修改时保留草稿或添加 `hold`。准备好后移除 hold 并转为 Ready。普通同仓 PR 符合所有条件后会自动 squash 合并。如需指定人员审查，请在转为 Ready 前请求 reviewer。详见 [门禁和人工复核](docs/automation.md)。
6. 合并前若落后于 main，更新分支并重跑检查。不要强推 main 或关闭检查来消除红灯。

## 合并标准

说明这次完成了什么、如何在页面重现、还有哪些接口没接通。能构建、启动并正常演示最重要。代码风格、一般类型提示、重构建议和测试覆盖率不阻塞合并。会串单、重复收费、泄露资料或导致主流程中断的问题应先修复。工作流中的提示项仍会显示结果，详见[必需检查和提示项](docs/automation.md#合并前检查什么)。

## 自查命令

```sh
(cd backend && mvn -B --no-transfer-progress verify)
(cd frontend && npm ci && npm run build && npm test -- tests/smoke.spec.ts)
(cd frontend && npm run lint && npm run typecheck && npm test)
python3 -m unittest discover -s scripts/tests -v
git diff --check
```

CI 使用无写权限的托管运行器。后端任务额外使用临时 MySQL、Redis 和真实 JAR。修改工作流时用 actionlint 检查。切勿在带有 GitHub 写权限的环境执行不受信任的 PR 代码。

## 课程记录

所有模拟数据、测试日志与截图均需脱敏。由 AI 生成的代码在源码内说明来源与修改内容，PR 中记录验证结果。完整交互记录和个人提交材料留在本地，不放进公开仓库。提交代码即同意按本项目 MIT 许可提供相应原创内容。
