# 东软 AI 云脑诊疗平台需求分析文档

本次交付门诊 HIS。以虚构患者一次就诊为单位完成挂号、两次结算、检查回传、确诊和取药。交付范围为 [13 项主线和分岗位验收动作](acceptance.md)，其余门诊能力按工单联调。接口及样例见 [API v1](api.md)。

## 核心业务流程

```mermaid
flowchart TD
  A[窗口 01 按排班挂号] --> B[医生 06 接诊]
  B --> C{07 病历录入}
  C -->|手工| D[医生核对并保存]
  C -->|AI| E[检索教学依据并生成可编辑草稿]
  E -->|确认| D
  E -->|放弃或超时| C
  D --> F[08 开立检查]
  F --> G[窗口 03 收检查费]
  G --> H[检查科 17 叫号与核对]
  H --> I[18 登记执行]
  I --> J[19 录入报告]
  J --> K[医生 10 重开本次挂号]
  K --> L[11 核对报告]
  L --> M[13 人工确诊]
  M --> N[14 开立处方]
  N --> O[窗口 03 收药费]
  O --> P[药房 25 核对库存并发药]
  P --> Q[本次就诊结束]
```

## 账号与权限矩阵

| 角色与教学账号 | 可以处理 | 禁止或限制 |
| --- | --- | --- |
| REGISTRATION · window | 01–05，选择当班医生、按挂号收费及核对流水 | 无病历正文、报告、处方用法写权限 |
| DOCTOR · doctor1、doctor2 | 06–16，本人名下挂号和病历、开立医技与处方、查阅报告、确认 AI 草稿 | 不读取其他医生记录，不代收款或发药 |
| CHECK · check | 17–20，本部门检查队列、执行、填写报告 | 不执行未付项目，不能处理检验单 |
| LAB · lab | 21–24，本部门检验 | 不处理检查、处置或药品 |
| PHARMACY · pharmacy | 25–28，已结算处方发药和退药 | 不读取病历，不能重复出库 |
| DISPOSAL · disposal | 29–32，本部门已缴处置 | 禁止其他科室或其他类别的医技单 |
| PATIENT · patient | 查询本人脱敏基本资料 | 不以患者 ID 获取他人信息 |
| ADMIN · admin | 当前身份和公开科室，系统管理扩展预留 | 不授予全院病历访问权 |
| PREVIEW · preview | 当前身份和公开目录，演示导航 | 无业务读写 |

## 数据模型和边界

| 业务 | 参考对象对应的表 | 关键关系 |
| --- | --- | --- |
| 人员与排班 | employee、department、work_schedule、registration_level、settlement_type | 员工绑定岗位和科室，排班关联医生和号别，按当天午别使用 |
| 就诊 | registration、medical_record、disease、record_disease | 同一患者可多次挂号。挂号与病历一对一，病历与疾病多对多 |
| 医技 | service_item、exam_application、lab_application、disposal_application | 项目决定价格和执行科室，申请与订单一对一 |
| 药品 | prescription_line、drug | 处方行的 record_id 关联 medical_record.id，drug_id 关联 drug.id，按 order_id 找到本次挂号 |

另有 patient（主索引与 chart_no）、clinic_order（按本次挂号和病历保存不可由客户端篡改的金额快照）、payment_entry（正收负退）、stock_entry（出入库增量）。流水按订单和操作类型唯一。不能用患者 ID 或病历号替代挂号 ID。空库按 backend/src/main/resources/db 下 schema.sql、data.sql 的顺序导入，默认 H2 启动自动执行。只在空白教学库初始化。既有数据库请先备份，单独建库验证后再切换连接，回退时恢复原连接。

## 部署与服务治理

浏览器通过同源 /api 访问网关或反向代理。离开本机时用 HTTPS，限制转发来源，数据库和 Redis 仅限服务网段。单进程演示由 Spring Boot 管理数据源和缓存。若拆分挂号与医技服务，可向 Nacos 注册服务名与健康实例，由调用方发现在线地址，并按环境命名空间管理非敏感配置。凭据另行注入，禁止把患者资料和令牌放入配置中心。当前单体没有启动 Nacos 集群。
