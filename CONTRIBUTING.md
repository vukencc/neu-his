# AI 导诊贡献指南

从[四步验收表](docs/acceptance.md)和[五人分工](docs/team.md)定位自己的任务。字段统一查[接口规范](docs/api.md)。一张工单一个分支，目标为 main，未完成时保持草稿。涉及其他人组件的接口调整先与 D1 对齐。

## 自查命令

```sh
(cd backend && mvn -B verify)
(cd frontend && npm ci && npm run lint && npm run typecheck && npm test && npm run build)
node --test tests/miniprogram/*.test.cjs
python3 -m unittest discover -s scripts/tests -v
git diff --check
```

提交时附模拟数据下的一条通路和一个失败场景，注明实际人工修改与 AI 协助。严禁提交个人资料、密钥、模型权重、令牌或原始对话。修改工作流时另跑 actionlint。禁止在 PR 上运行带写权限的项目代码。

代码风格、一般类型提示和重构建议不阻塞。构建失败、问询无法继续、跨会话串号、未经确认执行工具和重复扣号必须修复。详见[自动评审](docs/automation.md)。不强推或绕过 main 保护。
