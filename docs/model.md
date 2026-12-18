# 模拟分诊的本机模型

仅供课程演示，使用虚构症状和教学号源。模型会选错科室或医生，使用前请核对列表。请勿输入真实身份信息，也不要据此作医疗决定。

## 启动

本机实测环境为 Apple Silicon、Java 17、[llama.cpp b13435](https://github.com/ggml-org/llama.cpp/releases/tag/b13435) 和 [Qwen2.5-0.5B-Instruct Q4_K_M](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/blob/main/qwen2.5-0.5b-instruct-q4_k_m.gguf)。在发布页选择与操作系统匹配的软件包并解压，将权重文件放到 `llama-server` 同一目录。仓库不附带二进制和权重。

在该目录启动推理服务，保持终端运行。

```bash
echo '74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db  qwen2.5-0.5b-instruct-q4_k_m.gguf' | shasum -a 256 -c - &&
./llama-server -m qwen2.5-0.5b-instruct-q4_k_m.gguf \
  --host 127.0.0.1 --port 18089 --alias his-local -c 2048 -np 1 \
  --no-webui --no-slots --no-cache-prompt --log-disable
```

在另一终端运行 `curl -fsS http://127.0.0.1:18089/health`，确认返回 `{"status":"ok"}` 后启动后端。服务仅绑定本机，默认单路推理。模型服务与后端应运行在同一网络环境，后端只访问 `127.0.0.1`，不使用代理、不跟随重定向。端口冲突时同步修改启动参数 `--port` 及后端环境变量 `HIS_AI_PORT`。单次请求默认限时 10000 毫秒，可通过 Spring 参数 `--his.ai.timeout-ms=15000` 调整。

## 四项演示

| 演示 | 模型收到的内容 | 后端校验 |
| --- | --- | --- |
| 追问 | 已提取的模拟主诉、时长及对应阶段的候选问题 | 仅展示本轮允许的问题，依次询问不适、时长、伴随情况 |
| 推荐科室 | 主诉、时长、伴随症状和六科教学说明 | 仅接受指定科室名称，转换为内科 1、外科 2、皮肤科 3、耳鼻喉科 4、眼科 5、口腔科 6 |
| 排列可约医生 | 症状摘要及动态号源中各专长和可约排班号 | 模型挑选首选专长及其完整排班号组。只接受本轮提供的组合，其余可约号源依原顺序补齐，剔除重复和无余号记录 |
| 确认挂号 | 已确认的排班号、工具定义及指定的 `tool_choice` | 仅接受唯一的 `book_appointment` 工具调用，要求整数参数 `slotId` 与所选值完全一致。纯文本、重复参数、额外字段和多次调用均拒绝 |

适配器使用 Java HTTP 客户端调用本机 `/v1/chat/completions`。前三项用 JSON Schema 限定输出，挂号使用真实的 `tools` 与 `tool_calls`。挂号适配器只返回通过校验的调用编号，调用方负责用户确认、复核余号及数据库写入。模型不接收原始对话、证件号码、患者或医生姓名。适配器不记录请求和模型输出。

模型断开或 HTTP 异常时返回 `503 MODEL_OFFLINE`，超时返回 `504 MODEL_TIMEOUT`，越界或格式不合法返回 `502 MODEL_INVALID`。这些情况均不产生有效工具调用。异常后先检查健康接口、模型版本、别名和端口，再重新发起请求。

## 验证

在项目根目录执行。

```bash
cd backend
mvn -B -Dtest=TriageModelTest test
HIS_AI_LIVE=true mvn -B -Dtest=TriageModelLiveTest test
```

第一条测试命令使用临时回环 HTTP 服务覆盖断连、超时、越界、错误工具和参数篡改等路径。第二条必须有已启动的真实模型，无 `HIS_AI_LIVE=true` 时默认跳过。测试仅验证模型适配器，不写入挂号数据。

本机实测覆盖三阶段追问。以“3 天、没有其他症状”为背景，咳嗽、扭伤、皮疹、耳痛、眼睛痒、牙痛六组输入均选中对应演示科室。同一组九条模拟号源下，咳嗽和腹痛分别优先展示“呼吸与咳嗽”和“消化与腹痛”，并成功解析两次真实工具调用。改变症状组合后模型可能误分，例如“咳嗽、3 天、伴鼻塞”曾返回外科。测试样例的命中情况不能代表实际分诊准确率。

本模块由 Codex 辅助实现和验证，人工复核时请重点检查输入范围、科室映射、排班可用性及预约确认步骤。
