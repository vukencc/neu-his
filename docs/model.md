# 三端共用的模型配置

电脑网页、手机网页和微信小程序连接同一台 Spring Boot 后端。后端选择本地模型或云端 API，负责模型认证和工具校验。客户端只调用[导诊接口](api.md)。所有样例仅供教学，请勿使用真实病历、姓名、电话或证件。

## 在后端主机配置

默认连接本机 `http://127.0.0.1:18089/v1`，模型名称为 `his-local`，无需 API Key。沿用默认方式可直接跳到[本地模型启动](#本地模型启动)。

需要切换模式时，在项目根目录用运行后端的账号执行配置向导。

```sh
python3 backend/scripts/configure_ai.py
```

1. 选择 `local` 或 `cloud`。已有配置时先确认是否覆盖。输入 `reset` 可恢复默认本地地址和模型，并清空已保存的密钥。
2. 填写 Base URL、模型名称、API Key。密钥输入不回显。本地允许留空，云端三项必填。Base URL 保留供应商的版本路径，后端会追加 `/chat/completions`。
3. 核对待确认的模拟挂号，然后按[后端启动步骤](../backend/README.md#本机演示)重启服务。重新打开三个入口即可，无需重编译前端。已完成的挂号保留，旧会话失效。
4. 在隔离教学库执行 `python3 backend/scripts/triage_smoke.py`。这会实际占用一个教学名额，验证四步、跨会话拒绝、拒绝确认、重复请求和余号。健康检查通过只表示应用已启动。

向导使用 Python 3.9 及以上标准库，将密钥以**明文**写入 `~/.config/neu-his/model.properties`。在 macOS 和 Linux 上目录权限为 700，文件为 600。不要上传或分享此文件。后端启动时自动读取，测试 profile 不导入该文件。若不希望密钥落盘，请改用进程环境变量。

## 环境变量与配置示例

| 变量 | 作用 |
| --- | --- |
| `HIS_AI_MODE` | 默认 `local`，使用云端时填 `cloud` |
| `HIS_AI_BASE_URL` | 本地只允许 HTTP 或 HTTPS 的 127.0.0.1、localhost、[::1]。云端须使用可信的非回环 HTTPS 服务。禁止内嵌凭据、查询参数或片段 |
| `HIS_AI_MODEL` | 上游实际模型 ID。可带命名空间，如 `provider/model`。最多 200 个可见 ASCII 字符，不含空格、反斜杠、美元符号或井号 |
| `HIS_AI_API_KEY` | 仅后端读取。填写原始值，后端按 Bearer 方式发送。最多 4096 个可见 ASCII 字符，不含空格、反斜杠或美元符号 |
| `HIS_AI_PORT` | 兼容原本地启动方式。仅在未指定本地 Base URL 时生效，默认 18089 |
| `HIS_AI_TIMEOUT_MS` | 单次模型请求的正毫秒数，本地默认 10000，云端默认 20000。三端请求超时均为 24 秒，调整时留出传输和复核时间 |

前四项按来源整组读取。环境变量优先于向导文件，不会从低优先级配置补齐密钥。**只要提供密钥，就必须在同一来源明确填写模式、Base URL 和模型名称**，本地模式也适用。只设置 `HIS_AI_API_KEY` 会导致启动失败。更换密钥时，请重新运行向导或同时设置上述四个环境变量。若改用向导，先清除后端已有的同名环境变量及启动参数。端口和超时独立读取。不要在命令行参数、`VITE_*`、小程序 `config.js` 或 GitHub CI 中填写密钥。

下面是在 `backend/` 下运行已构建 JAR 的 Bash 示例。先提供 `DB_PASSWORD`，并将服务地址及模型改为获准使用的值。密钥只在子进程内读取。

```bash
(
  export HIS_AI_MODE=cloud
  export HIS_AI_BASE_URL=https://api.example.org/v1
  export HIS_AI_MODEL=provider/model
  read -r -s -p "API Key: " HIS_AI_API_KEY
  echo
  export HIS_AI_API_KEY
  java -Dserver.address=127.0.0.1 -jar target/his-service.jar
)
```

本次联调用 [OpenCode Go](https://opencode.ai/docs/console/go/#endpoints) 的 `https://opencode.ai/inference/go/openai/v1` 与 `deepseek-v4.1-flash`。可用模型、用量限制和适用场景以[供应商说明](https://opencode.ai/docs/console/go/#where-can-i-use-it)及账户权限为准。后端标明自己的应用名称，每轮生成单独的随机 `x-opencode-session`，与 API Key、导诊凭据及挂号编号完全分开。OpenCode 的 DeepSeek 请求关闭思考输出。其他域名不附加这两个供应商专用设置。

## 本地模型启动

本机实测环境为 Apple Silicon、Java 17、[llama.cpp b13435](https://github.com/ggml-org/llama.cpp/releases/tag/b13435) 和 [Qwen2.5-0.5B-Instruct Q4_K_M](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/blob/main/qwen2.5-0.5b-instruct-q4_k_m.gguf)。在发布页选择与操作系统匹配的软件包并解压，将权重文件放到 `llama-server` 同一目录。仓库不附带二进制和权重。

在该目录启动推理服务，保持终端运行。

```bash
echo '74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db  qwen2.5-0.5b-instruct-q4_k_m.gguf' | shasum -a 256 -c - &&
./llama-server -m qwen2.5-0.5b-instruct-q4_k_m.gguf \
  --host 127.0.0.1 --port 18089 --alias his-local -c 2048 -np 1 \
  --no-webui --no-slots --no-cache-prompt --log-disable
```

另开终端运行 `curl -fsS http://127.0.0.1:18089/health`，确认模型就绪。模型服务与后端应能通过回环地址互访。若更换端口，同步修改 Base URL 或未设地址时的 `HIS_AI_PORT`。

## 模型接口和验收边界

两种模式均使用兼容 Chat Completions 的 JSON 请求。服务须支持严格的 `json_schema`、原生 `tools`、指定函数的 `tool_choice` 与响应中的 `tool_calls`。后端不跟随重定向，不自动切换供应商，不接收用户指定的上游地址。请只在受控环境使用，云端会消耗账户额度。

| 环节 | 模型看到的数据 | 服务端核对 |
| --- | --- | --- |
| 问询 | 已提取的主诉、时长和当轮候选问题 | 只接受缺失项对应的问题。支持小数时长。仅当整个分句是明确否认的症状列表时才延续否定。遇到“不能说没有”或“持续加重”等表述，单独检查紧急提示词 |
| 推荐 | 主诉、时长、伴随标签、六科教学范围 | 先校验模型选项。有效科室与教学主诉冲突时，按主诉限定候选再问一次。复核失败则报错。用户始终可以改选 |
| 排序 | 受控摘要、可约专长和班次编号组 | 模型返回的完整分组须在本次候选内。明确匹配主诉的教学专长有号时优先显示。若多组匹配则保留模型选中的匹配组。无直接匹配时沿用模型顺序。其余可约号源依原顺序补齐 |
| 挂号 | 本人已确认的班次编号和工具定义 | 只接收一个有调用 ID 的原生 `book_appointment`，只允许一个整数参数 `slotId`，须等于用户确认值。拒绝附带正文、纯文本、重复键、额外参数和多次调用 |

[教学目录](../backend/src/main/java/org/openhis/triage/model/TeachingCatalog.java)用于核对 15 种主诉，不提供诊断。模型不接触自由输入原文、医生姓名、会话凭据或数据库。挂号只由后端在同一事务中复核并写入。通常工具调用的 `finish_reason` 为 `tool_calls`。实测 OpenCode 也可能返回 `stop`，仅对该主机接受这一标记，完整工具调用的校验保持相同。

配置不合法时启动失败。模型连接失败或非 200 响应返回 `503 MODEL_OFFLINE`，超时返回 `504 MODEL_TIMEOUT`，模型内容或工具不合法返回 `502 MODEL_INVALID`。先检查地址、模型名、认证、配额和功能支持。若确认结果未知，先查询状态。若原会话已失效，联系维护者核对结果后再重开。

## 复测

在仓库根目录执行。第一组无需密钥。最后一条只调用本地模型，须先启动上面的推理服务。真实云端联调通过启动已配置的后端及前文的四步脚本完成。

```sh
python3 backend/scripts/test_configure_ai.py
(cd backend && mvn -B verify)
(cd backend && HIS_AI_LIVE=true mvn -B -Dtest=TriageModelLiveTest test)
```

[三端实测记录](verification.md)列出设备模拟范围、回执和余号核对结果。模型在教学样例以外仍可能误选，使用者应自行核对科室、专长和时间。
