# 云诊 HIS

[![CI](https://github.com/vukencc/neu-his/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/vukencc/neu-his/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-MIT-00776E)](LICENSE)

五人协作的门诊教学工程。用同一次模拟挂号串起接诊、检查、缴费、结果回传和发药。本项目仅使用虚构数据，不用于实际诊疗。

[认领任务](https://github.com/vukencc/neu-his/issues) · [五人分工](docs/team.md) · [联调接口](docs/api.md) · [需求与权限](docs/requirements.md) · [32 项验收矩阵](docs/acceptance.md) · [如何提交 PR](CONTRIBUTING.md) · [自动评审](docs/automation.md)

## 当前可运行的部分

- 浏览器中切换 6 个院内岗位，展开 32 个功能入口，查看其中 13 项主线任务。未实现的业务显示“待开发”。
- Vue 3 工作台通过 Vite 代理请求 Spring Boot，MyBatis 从数据库读取有效科室。支持搜索、刷新与失败重试。
- 默认使用 H2 内存库，支持 MySQL 与 Redis 联调。Spring Security 仅放行科室目录和健康检查。处方状态示例及访问限制有回归测试。

登录与 JWT、业务表单、费用事务、AI 草稿和压力测试按工单推进。菜单切换仅用于预览，不代表取得了相应业务权限。

## 本地启动

需要 JDK 17、Maven 3.6.3+、Node.js 24、npm 和 Python 3.9+。从项目根目录打开两个终端。

**终端一 · 后端**

```sh
cd backend
mvn -B verify
java -jar target/his-service.jar
```

**终端二 · 前端**

```sh
cd frontend
npm ci
npm run dev
```

访问 <http://127.0.0.1:5173/>。科室目录应显示内科、外科和检验科。另开终端在根目录执行 `python3 backend/scripts/smoke.py`，核对运行中的服务和访问限制。重启默认后端会重建演示数据。

| 目录 | 内容 |
| --- | --- |
| [backend/](backend/README.md) | Spring Boot、Spring Security、MyBatis、SQL、可选 Redis 及 MySQL 配置 |
| [frontend/](frontend/README.md) | Vue 3、TypeScript、Element Plus、Axios、Vitest |
| [docs/](docs/team.md) | 工单、分工、联调依赖、验收与交付 |
| [scripts/](scripts/) | 工单创建、审查与合并规则、离线自动化测试 |

## 从哪里开始

D2 至 D5 可直接复制自己的 [Agent 开工提示词](docs/start-prompts.md)。每段都包含工单、开发范围、页面入口和验证步骤。

| 开发者 | 主责 | 第一张任务 |
| --- | --- | --- |
| D1 | 架构与数据模型、身份安全、事务、AI、性能和发布 | [T01](https://github.com/vukencc/neu-his/issues/1) 契约与权限矩阵 |
| D2 | 挂号收费窗口 | [T04](https://github.com/vukencc/neu-his/issues/4) 挂号及两次结算 |
| D3 | 门诊病历与确诊界面 | [T05](https://github.com/vukencc/neu-his/issues/5) 接诊到确诊 |
| D4 | 检查流程与医技组件 | [T06](https://github.com/vukencc/neu-his/issues/6) 申请、执行和报告 |
| D5 | 处方明细与药房界面 | [T07](https://github.com/vukencc/neu-his/issues/7) 处方及发药 |

[第一次联调与提交流程](docs/first-pr.md) 提供从选任务到确认合并的完整示例。

主分支采用 PR 和 squash 合并。将工作保留为草稿，准备好接受自动评审时再转为 Ready。贡献前请阅读 [安全约定](SECURITY.md)。

业务场景参考[东软云医院课程案例](https://www.yuque.com/neuedu/campus/odwkgm)。本仓库的原创代码和文档采用 [MIT 许可](LICENSE)。课程原件、外部素材及第三方库的权利归各自权利人。
