# 微信小程序运行与联调

[三端验收](acceptance.md) · [接口契约](api.md) · [联调记录](verification.md)

微信小程序使用原生 WXML、WXSS 和 JavaScript。电脑和手机网页继续使用 Vue。三个入口共享同一套 Spring Boot、模型与 MySQL 库存，分别创建会话。全程仅用虚构的教学样例。

[模型模式、Base URL、模型名和 API Key](model.md) 由后端统一配置。小程序的 `apiOrigin` 始终指向导诊后端，不能填写模型供应商地址或 API Key。切换模式只需重启后端并在小程序里重新进入。

## 在开发者工具里启动

1. 按[本地启动](../README.md#本地启动)准备数据库、模型和后端。默认后端在本机 8080 端口。小程序不依赖 Vite，也无需构建 npm 包。
2. 登录[微信开发者工具](https://developers.weixin.qq.com/miniprogram/dev/devtools/download.html)，选择“导入项目”，目录选仓库中的 [miniprogram](../miniprogram/)。选择“小程序”和“不使用云服务”。AppID 栏选择“测试号”或填写有权限的项目 AppID。仓库留空该字段，导入后请将个人设置留在本机。命令行自动化需要有效的 AppID，通用占位值可能被拒绝。
3. [config.js](../miniprogram/config.js) 中的 `apiOrigin` 默认是 `http://127.0.0.1:8080`，仅供开发者工具连接同一电脑的后端。更换端口时只改这个值，不加结尾斜杠或 API 路径。
4. 本地 HTTP 联调时，在项目“详情 → 本地设置”勾选“不校验合法域名、web-view（业务域名）、TLS 版本以及 HTTPS 证书”，然后编译。此项仅作本机调试，仓库保留域名校验。普通手动编译无需打开 IDE 命令行服务端口。
5. 看到第一问后依次选择“咳嗽”“3天”“没有”。采纳或改选科室，筛选日期和时段，选班次后先核对。点击“确认模拟挂号”会实际扣减一个教学名额。回执可复制编号或完整信息，自动复制被拒绝时可长按选择。重新导诊不会撤销已写入的挂号。

遇到“无法连接”先检查模型和后端是否启动、`apiOrigin` 是否对应实际端口，再检查本地网络校验设置。确认请求中断时请保留页面，点“核对最新状态”。若结果未知且会话失效，页面显示“挂号结果待核验”。先请维护者核对数据库记录，再点击“已核对结果，重新导诊”，避免再次占号。

## 真机、体验版与发布

手机上的 `127.0.0.1` 指向手机自身。准备已授权的小程序 AppID 和手机可访问的 HTTPS 服务，在微信公众平台配置 request 合法域名，将 `apiOrigin` 改为该服务的 HTTPS 地址，恢复域名校验。网关只需转发下文 API，保留请求方法、JSON、Authorization 和响应状态码。模型、数据库、模型密钥留在服务端。详见[微信网络配置](https://developers.weixin.qq.com/miniprogram/dev/framework/ability/network.html)。

体验版与正式版拒绝本机 HTTP 配置。真机复测应实测键盘、长按复制、切到后台再返回、弱网核验及同班次余号同步。在本人点击确认前不得调用挂号工具。开发者工具的模拟器验证不代表已经上传体验版或完成真机验收。

## 代码与数据流

| 位置 | 职责 |
| --- | --- |
| [pages/triage](../miniprogram/pages/triage/) | 单页面切换四步，保留问询进度、上次选择、筛选和回执。紧急提示阻止进入挂号 |
| [lib/api.js](../miniprogram/lib/api.js) | 通过 wx.request 访问 `/api/v1/triage`，设置 24 秒超时，除创建会话外均带本次凭据 |
| [lib/state.js](../miniprogram/lib/state.js) | 校验阶段、科室、排班和回执。成功信息须与确认前的号源、科室、医生、日期、时段、金额一致 |
| [lib/view.js](../miniprogram/lib/view.js) | 投影可显示的字段，按后端顺序筛选有余号的班次。复用网页端的教学专长说明与文案 |
| [assets](../miniprogram/assets/) | 与网页相同的品牌图标和导诊助手 SVG |

POST /sessions 创建会话。POST /messages、/departments/select、/slots/select 依次问询、选科和选班次。仅在 PENDING 且用户明确确认后 POST /confirm。请求含服务器提供的 revision、confirmationId 和 confirmed。工具调用与事务由后端负责。参见[完整请求体和错误码](api.md)。

遇到 409 先 GET /state。确认超时、回执缺失或字段矛盾时禁用再次提交，只能主动核验。返回 BOOKED 显示原回执，仍为 PENDING 才允许用户再次明确确认。重新开始通过 DELETE /sessions/current 结束本次会话。卸载页面时中止请求、丢弃本地引用并忽略迟到响应。令牌和确认编号均不进入渲染数据、本地存储或回执。

## 复测命令

在仓库根目录使用 Node 24。第一条命令在 CI 中运行，模拟微信平台 API，执行真实 Page 处理函数，覆盖正常和失败路径。第二条命令将 wx.request 桥接到真实 HTTP 服务，需先启动连接独立验收库的后端和模型，显式指定本机后端端口。它会创建两笔模拟挂号，故意丢弃一次已成功的响应，并检查核验恢复、旧会话失效与紧急中止。

```sh
node --test tests/miniprogram/*.test.cjs
SERVER_PORT=18284 node tests/miniprogram/live.cjs
```

两条命令均不操作微信账号。渲染和触控另按上面的导入流程及[验收表](acceptance.md)检查。
