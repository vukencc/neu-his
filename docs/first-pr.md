# 第一次联调与提交

从 [任务列表](https://github.com/vukencc/neu-his/issues) 按岗位选择一张 P0 工单。未拿到写权限的同学使用 fork 发起 PR，无需共享账号、私钥或令牌。下文以 [T04 挂号窗口](https://github.com/vukencc/neu-his/issues/4) 为例。

## 确认起点

1. 按 [快速启动](../README.md#本地启动) 启动前后端，打开工作台。选择挂号收费员，展开 01 窗口挂号。
2. 在科室目录中输入“检验”。结果应只剩检验科，清空输入后恢复三个启用科室。这个动作只验证数据通路。
3. 在浏览器网络面板核对请求路径为 `/api/v1/departments`。对照后端 `DepartmentController`、`DepartmentCatalog`、`DepartmentMapper` 和 `department` 表，解释停用科室为何不显示。
4. 接口未交付时，可按 [T01](https://github.com/vukencc/neu-his/issues/1) 的约定先写前端组件测试。PR 中说明哪些是模拟响应，保留一项真实联调任务。

## 提交一次独立变更

在项目根目录操作。示例假定 origin 指向自己有写权限的仓库，main 已与上游同步，并使用干净的工作区。

```sh
git switch main
git pull --ff-only
git switch -c feat/t04-registration
```

完成改动和 [检查](../CONTRIBUTING.md#自查命令) 后，逐项选择变更。新建文件需要用具体路径单独添加。提交前确认暂存区没有环境文件、课程原件或真实个人资料。

```sh
git add -p
git diff --cached --check
git diff --cached
git commit -m "feat(registration): 支持按科室筛选医生"
git push -u origin HEAD
```

创建指向 `vukencc/neu-his:main` 的草稿 PR，附工单号、验证步骤与测试结果。只有部分完成时写“关联 #4”，完整满足验收条件后再使用关闭工单的关键词。

## 观察合并结果

将 PR 转为 Ready 后，在 Checks 中查看 frontend、backend、policy，在提交状态和评审记录中核对 codex/review。标记为 advisory 的步骤只作提示。新增提交会使之前版本的评审失效。遇到阻断问题时查看 [自动评审规则](automation.md)，不要绕过保护。合并后在 main 拉取最新代码，确认 [验收矩阵](acceptance.md) 对应的行为。
