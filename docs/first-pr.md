# 第一次联调

1. 在[分工](team.md)中确认自己的工单和组件，复制[对应的提示词](start-prompts.md)。开发前核对[接口契约](api.md)，避免自行增加后端字段。
2. 从最新 main 创建独立分支。没有写权限时可从本人的 fork 发起 PR。
3. 按[启动说明](../README.md#本地启动)准备独立的 MySQL 教学库，选择[模型模式](model.md)，启动后端和前端，用“咳嗽、3天、无其他不适”走一次完整模拟挂号。选择班次后先查余号，明确确认并收到回执后再查一次。只减少一个名额才符合预期。
4. 在 frontend 下运行 npm ci、npm run lint、npm run typecheck、npm test、npm run build。修改后端时另在 backend 下运行 mvn -B verify。以模拟数据分别记录正常情况和失败重试。
5. 只提交本工单涉及的文件。创建指向 main 的草稿 PR，关联实际工单，写明如何复现和哪些步骤尚未验证。准备好后转 Ready。检查结果见[自动评审](automation.md)。
