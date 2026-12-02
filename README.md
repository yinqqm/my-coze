# simple-ai-alibaba-demo

一个基于 **Spring AI Alibaba Graph** 的可视化 AI 工作流编排示例：在浏览器里拖拽节点、连线、配置参数，保存时把工作流 JSON 编译成 `StateGraph` 并落盘，运行时通过 SSE 实时推送节点状态、LLM 流式输出与最终状态。

## 演示视频

<video src="assets/演示视频.mp4" controls width="720"></video>

[▶ 打开 / 下载演示视频（MP4，约 6 MB）](assets/演示视频.mp4)（部分平台不支持内联播放，可点击链接查看）。

## 功能特性

- 可视化编辑器：添加/拖动节点、拖拽端口连线、选中后按 `Delete` 删除、属性面板配置参数
- 工作流以 JSON 文件持久化到 `data/workflows/`，页面可列出并加载已保存的工作流
- 保存即编译：保存前进行完整校验（唯一开始节点、连通性、无环、节点类型、连线合法性等）
- 流式运行：SSE 推送 `run_start`、`node_start`、`token`、`node_end`、`node_error`、`alert`、`run_end`、`error` 事件，前端同步显示节点状态与运行日志
- 内置节点：开始输入、大模型（流式输出）、数据库查询（Mock）、弹窗提示
- 内置示例工作流 `data/workflows/translation.json`（输入 → 翻译 → 弹窗）
- 另包含一个硬编码图的演示接口 `/test`（生成句子 → 翻译成英文），用于对比「代码定义图」与「JSON 定义图」两种方式

## 技术栈与环境要求

| 组件 | 版本 / 说明 |
| --- | --- |
| JDK | 17+ |
| Maven | 3.6+，用于构建运行 |
| Spring Boot | 3.3.4（Web、Thymeleaf） |
| Spring AI | 1.0.3（OpenAI 兼容协议自动装配、`ChatClient`） |
| Spring AI Alibaba | 1.0.0.4（`spring-ai-alibaba-graph-core`） |
| 前端 | 原生 JavaScript + SVG + Thymeleaf 模板，无额外前端构建步骤 |
| 大模型 | 阿里云百炼 OpenAI 兼容端点（也可换成其他 OpenAI 兼容服务） |

## 快速开始

### 1. 配置模型访问

编辑 `src/main/resources/application.yml`：

```yaml
spring:
  ai:
    openai:
      api-key: ${SPRING_AI_OPENAI_API_KEY}   # 建议用环境变量，不要提交明文密钥
      base-url: https://<你的百炼端点>/compatible-mode/
      chat:
        options:
          model: qwen-plus
server:
  port: 8873
workflow:
  store-dir: data/workflows
```

> 仓库中的 `application.yml` 目前带有示例密钥，请务必替换为你自己的 API Key，并避免将其提交到公开仓库。工作流 ID 与节点配置会写入 `data/workflows/*.json`，数据库节点中的密码也会明文保存在其中，注意保护。

### 2. 启动

```bash
mvn spring-boot:run
```

或先打包再运行：

```bash
mvn clean package
java -jar target/simple-ai-alibaba-demo-1.0-SNAPSHOT.jar
```

### 3. 打开编辑器

访问 <http://localhost:8873/editor>（`/` 会重定向到该页面）。

首次使用建议先点击左侧「翻译」加载内置示例，然后：

1. 点击「开始输入」节点，在属性面板点击「▶ 运行工作流」
2. 在运行参数弹窗中填写 `question`（例如「今天天气很好」）
3. 观察画布上的节点状态、输出区的流式翻译结果，以及最后的弹窗提示

也可以从左侧面板添加节点、从节点右侧圆点拖到另一节点左侧圆点完成连线，最后点击「保存并编译」。

### 4. 命令行调用示例

```bash
curl.exe -N -X POST http://localhost:8873/api/workflows/translation/run/stream \
  -H "Content-Type: application/json" \
  -d "{\"question\":\"今天天气很好\"}"
```

Windows PowerShell 请使用 `curl.exe`；Linux/macOS 使用 `curl` 即可。SSE 响应示例：

```
event: token
data: {"type":"token","nodeId":"llm_1","data":{"variable":"result","delta":"The weather"}}
```

## 工作流定义

工作流就是一个 JSON 文件，结构如下（完整示例见 `data/workflows/translation.json`）：

```json
{
  "id": "translation",
  "name": "翻译",
  "nodes": [
    {
      "id": "input_1",
      "type": "input",
      "name": "开始",
      "config": { "mappings": [ { "inputKey": "question", "variable": "user_input" } ] },
      "position": { "x": 60, "y": 79 }
    },
    {
      "id": "llm_1",
      "type": "llm",
      "name": "大模型",
      "config": {
        "model": "qwen-plus",
        "systemPrompt": "你是一名专业的翻译专家，请将用户输入的句子翻译成英文。",
        "userPrompt": "{{user_input}}",
        "temperature": 0.7,
        "outputVariable": "result"
      },
      "position": { "x": 364, "y": 83 }
    }
  ],
  "edges": [ { "from": "input_1", "to": "llm_1" } ]
}
```

Prompt 与弹窗内容支持 `{{变量名}}` 模板，变量来自上游节点的输出。`llm` 节点的 `model` 会覆盖 `application.yml` 中的全局默认模型；留空则使用全局默认模型。

### 节点类型

| `type` | 名称 | 主要配置 | 写入的状态变量 |
| --- | --- | --- | --- |
| `input` | 开始输入 | `mappings`：`inputKey`（运行入参）→ `variable`（内部变量名） | 映射中声明的 `variable` |
| `llm` | 大模型 | `model`、`systemPrompt`、`userPrompt`、`temperature`、`outputVariable` | `outputVariable`（默认 `result`） |
| `db` | 数据库查询 | `dbType`（`mysql`/`postgresql`）、`url`、`username`、`password`、`inputVariable`、`outputVariable` | `outputVariable`（默认 `db_result`，值为结果行的 JSON 文本） |
| `alert` | 弹窗提示 | `variable`（弹出指定变量值）或 `message`（自定义模板）；两者留空则显示所有上游变量 | 无 |

### 保存时的校验规则

- 工作流 ID 仅允许字母、数字、下划线、连字符，最长 64 位（同时防止路径穿越）
- 至少有一个节点；节点 ID 不重复；节点类型必须已注册；连线两端必须存在
- 图必须为有向无环图（Kahn 算法检测，暂不支持循环）
- 有且只有一个 `input` 开始节点，且它不能有上游连线，所有其他节点必须能从它到达
- 编译成功后才落盘；无入边/无出边的节点自动连接到 `START`/`END`

## HTTP 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/` | 重定向到 `/editor` |
| `GET` | `/editor`、`/editor?id=<id>` | 编辑器页面，带 `id` 时加载指定工作流 |
| `POST` | `/api/workflows` | 保存并编译工作流，请求体为 `WorkflowDef` JSON，返回 `{"id":"...","status":"compiled"}` |
| `POST` | `/api/workflows/{id}/run/stream` | 从开始节点运行，请求体为运行入参对象，返回 `text/event-stream` |
| `GET` | `/test?msg=xxx` | 运行代码中硬编码的示例图，返回最终状态数据 |

SSE 事件的 JSON 结构为 `{"type":"...","nodeId":"...","data":{...}}`：

| 事件 | 含义 |
| --- | --- |
| `run_start` | 开始运行，`data.runId` 为本次运行 ID |
| `node_start` / `node_end` | 节点开始/结束，`node_end.data` 为该节点输出 |
| `token` | 大模型流式增量，`data.variable` 为输出变量名、`data.delta` 为文本片段 |
| `alert` | 弹窗节点消息，`data.message` |
| `node_error` / `error` | 节点失败 / 整体运行失败 |
| `run_end` | 运行完成，`data` 为最终状态（已剔除内部键） |

接口的 `IllegalArgumentException`、`GraphStateException` 返回 400，工作流不存在返回 404，错误体为 `{"message":"..."}`。

## 项目结构

```
.
├── pom.xml
├── assets/演示视频.mp4              # 演示视频
├── data/workflows/                 # 工作流 JSON 落盘目录（自动生成）
│   └── translation.json            # 内置示例：翻译工作流
└── src
    ├── main
    │   ├── java/com/knigh/alibaba/demo
    │   │   ├── App.java                    # Spring Boot 启动类
    │   │   ├── config/                    # 示例图、线程池等 Bean 配置
    │   │   ├── constant/                  # 示例图状态键
    │   │   ├── controller/                # 页面、工作流 API、/test
    │   │   ├── engine/                    # WorkflowCompiler（JSON → StateGraph）、WorkflowRepository
    │   │   ├── exception/                 # API 异常处理
    │   │   ├── model/                     # WorkflowDef / NodeDef / EdgeDef / WorkflowEvent
    │   │   ├── nodes/                     # 各类 NodeHandler 与示例图节点
    │   │   ├── service/                   # 保存/运行、SSE 事件总线、数据库查询（Mock）
    │   │   └── util/                      # {{变量}} 模板渲染
    │   └── resources
    │       ├── application.yml
    │       ├── templates/editor.html
    │       └── static/js|css/editor.*     # 编辑器前端
    └── test/java/com/knigh/AppTest.java   # Maven 原型测试
```

## 扩展新节点类型

1. 后端实现 `nodes/node/NodeHandler` 接口并用 `@Component` 注册，实现 `type()`、`label()`、`build()`、`outputKeys()`；`build()` 返回 `NodeAction`，通过 `state.data()` 读取上游变量，返回要写入状态的 `Map`。
2. 前端在 `static/js/editor.js` 的 `SCHEMAS` 中新增同名的 `label`、`defaults()`、`summary()`、`outputVars()`，并在 `renderProps()` 中补充属性表单。

编辑器左侧的节点面板由后端所有 `NodeHandler` 自动生成，无需额外改动。

## 已知限制

- `db` 节点目前由 `MockDbQueryService` 返回模拟数据，并未真正连接数据库；其入参包含 `error` 时会故意抛异常，便于演示节点失败效果。需要真实查询时实现 `DbQueryService`。
- 不支持循环/条件分支/并行汇聚等图结构；编译后的图缓存在内存中，`workflowExecutor` 为无界 `newCachedThreadPool`，仅供演示。
- 工作流 JSON 中可能包含数据库密码，且服务没有鉴权、数据只存本地文件，请勿直接用于生产环境。
- `mvn test` 当前只有一个 Maven 原型生成的占位测试，尚无业务逻辑的自动化测试。
