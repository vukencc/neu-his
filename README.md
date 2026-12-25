# 云诊 · AI 导诊与模拟挂号

患者描述不适，模型追问关键信息，协助选择科室。服务端查询真实可用的教学排班，模型按症状与专长排列候选。用户核对医生、日期、时段与挂号费，明确确认后通过 Tool Calling 完成一次模拟挂号。

[组员开工提示词](docs/start-prompts.md) · [分工](docs/team.md) · [需求流程](docs/requirements.md) · [接口规范](docs/api.md) · [验收](docs/acceptance.md) · [工单](https://github.com/vukencc/neu-his/issues)

## 从哪里开始

| 成员 | 负责范围 | 工单 |
| --- | --- | --- |
| D1 | 会话、模型、排班、挂号事务和联调基座 | [T01](https://github.com/vukencc/neu-his/issues/1) |
| D2 | 问询和信息采集 | [T04](https://github.com/vukencc/neu-his/issues/4) |
| D3 | 科室建议与自主改选 | [T05](https://github.com/vukencc/neu-his/issues/5) |
| D4 | 出诊医生与班次选择 | [T06](https://github.com/vukencc/neu-his/issues/6) |
| D5 | 挂号确认、异常恢复与回执 | [T07](https://github.com/vukencc/neu-his/issues/7) |

开发与验收只看这四步。从最新 main 创建任务分支并联调。各人保留独立任务分支，按[贡献指南](CONTRIBUTING.md)提 PR。

## 本地启动

准备 Java 17、Maven、Node.js 24、npm、Python 3 和 MySQL 8.4。日常运行使用 MySQL，H2 只用于 Maven 测试。挂号记录和余号在重启后保留，导诊会话随服务进程结束而失效。

1. 首次部署按[数据库初始化步骤](docs/schedule.md#mysql-初始化)准备专用库和运行账号，已有同结构的库不要重复导入。
2. 按[后端配置](backend/README.md#数据库连接)在启动后端的终端设置 `DB_PASSWORD`。默认访问 `127.0.0.1:3306/neu_his`，账号为 `neu_his`。
3. 按[模型启动说明](docs/model.md)启动支持原生工具调用的本机模型，默认端口为 18089。在仓库根目录执行以下命令。

```sh
(cd backend && mvn -B verify && java -Dserver.address=127.0.0.1 -jar target/his-service.jar)
```

服务就绪后，另开一个终端执行 `cd frontend && npm ci && npm run dev`，访问 <http://127.0.0.1:5173/>。模型连接失败时检查服务状态，禁止将模拟成功当成已挂号。

按“咳嗽 → 3天 → 没有”体验问询，核对推荐和号源再确认。也可在独立的教学库运行 `python3 backend/scripts/triage_smoke.py`，脚本会实际占用一个模拟名额，核对余号和重复请求的回执。

[后端运行](backend/README.md) · [前端运行](frontend/README.md) · [OpenAPI 文件](docs/openapi.yaml) · [排班和数据字典](docs/schedule.md) · [联调记录](docs/verification.md)

仅供教学。医生、排班和预约均为虚构数据，不连接医院。请勿输入真实个人信息。AI 仅提供就诊科室参考，不能作出诊断或代替急救。遵循[隐私规范](SECURITY.md)。
