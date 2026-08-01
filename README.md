# WanderMate AI 旅行助手

WanderMate 是一个个人使用、localhost 运行的响应式旅行助手 Web App。当前已具备 Vue 3 前端、Spring Boot 后端、H2 本地数据库、高德地图/路线，以及单 Agent、Spring SSE、LangGraph 八节点、复杂提案和用户旅行资料只读检索。所有 AI 写入都先展示提案，再由 Spring 校验并在用户确认后写入。

> 项目文档最近更新：2026-07-29

## 当前状态

### 已实现

- Vue 3 + TypeScript + Vite + Element Plus；
- 首页、创建、地图规划、我的计划、旅行详情五个路由；
- Spring Boot + JPA + H2 文件数据库；
- 旅行和行程项增删改查；
- 同日排序、跨日移动、锁定、完成和跳过；
- 鼠标/触屏拖拽、键盘 `Alt + ↑/↓` 和按钮排序；
- 高德真实地图、POI 搜索、路线计算和折线；
- RoutePlan/RouteLeg、路线版本、失效和历史查询；
- 路线历史兼容性校验与重新激活；
- 手机规划页“行程/地图/助手”三视图；
- 手机地点详情底部抽屉与桌面详情复用；
- Conversation、AgentRun、ChangeProposal、ProposalOperation、IdempotencyRecord 和 AuditEvent 持久化模型；
- 提案操作允许列表、幂等键唯一约束、乐观锁和审计数据边界；
- 受服务令牌保护的旅行上下文、预算汇总和确定性约束检查内部接口；
- FastAPI Agent Service、健康检查和 OpenAI Responses Provider 配置边界；
- 确定性单 Agent 路由：行程、预算、约束、地点、路线和天气能力状态；
- Spring `POST /api/v1/trips/{tripId}/assistant/query` SSE 网关与前端流式 API 客户端；
- 规划页“地点详情 / AI 助手”右栏切换、手机助手视图、流式回答、工具进度、来源、停止、重试和按旅行保留会话；
- 助手查询直接调用只读工具；单地点新增、删除和移动生成待确认提案，确认后才由 Spring 写入；
- 提案具备版本、锁定项、操作允许列表、幂等和审计保护；
- 删除型预算重规划：保护锁定地点、必去地点和酒店，复算路线交通成本并展示预算差异；
- 按旅行导入、列出和删除纯文本/Markdown 资料；Agent 只读检索时展示文件、段落和 `RAG` 来源；
- `AGENT_ENABLED=false`、`AGENT_WRITE_ENABLED=false` 默认关闭，Agent 故障不影响现有手动规划；
- 无地图 Key 时的静态地图和确定性估算兜底；
- 路由懒加载和第三方依赖分包。

### 部分完成

- 基础响应式布局已存在；
- 路线排序已有确定性逻辑，真实通勤成本的多候选优化待增强。

### 未实现

- Graph interrupt/resume、创建页 AI 与完整会话 API；
- 天气 API；
- PDF/Word 解析、向量 embedding 和资料上传管理 UI；
- 注册登录、多人协作和公开分享；
- 线上部署。

## 快速开始

环境要求：

- Node.js `>=20`
- Java 17 或更高版本
- Python 3.11 或更高版本

终端 1：

```bash
npm run dev:backend
```

终端 2：

```bash
npm install
npm run dev
```

打开：

[http://localhost:3000/](http://localhost:3000/)

后端默认地址：

[http://localhost:8080/](http://localhost:8080/)

## 地图配置

未设置地图 Key 时，应用自动使用静态地图，旅行和地点 CRUD 仍可使用。

启用高德地图：

```bash
export AMAP_JS_KEY="Web 端 Key"
export AMAP_SECURITY_CODE="Web 端安全密钥"
export AMAP_WEB_SERVICE_KEY="Web 服务 Key"
npm run dev:backend
```

变量模板见 `.env.example`。

内部只读工具默认关闭；配置随机服务令牌后，仅 Agent Service 可访问：

```bash
export WANDERMATE_AGENT_INTERNAL_TOKEN="至少 32 位随机字符串"
```

请求使用 `X-WanderMate-Agent-Token`，不要把真实令牌提交到 Git。

- `AMAP_JS_KEY` 和安全配置用于浏览器地图显示；
- `AMAP_WEB_SERVICE_KEY` 只由 Spring Boot 调用；
- 不要把真实 Key 提交到 Git；
- 本地 Web 端 Key 的允许域名应包含 `localhost`。

## Agent Service

首次安装：

```bash
cd agent-service
python3 -m venv .venv
.venv/bin/python -m pip install -e ".[dev]"
cp .env.example .env
```

若当前 macOS Python 报 `CERTIFICATE_VERIFY_FAILED`，使用 `PIP_CERT=/etc/ssl/cert.pem` 前缀重试安装，不要关闭 TLS 校验。

`OPENAI_API_KEY` 和 `OPENAI_MODEL` 未配置时服务仍可启动，`/health` 会明确报告未配置；简单只读任务不依赖 LLM，健康检查和测试不会发起真实 OpenAI 请求。

启用只读助手网关时，Spring 与 Agent 必须使用相同内部令牌：

```bash
export WANDERMATE_AGENT_INTERNAL_TOKEN="至少 32 位随机字符串"
export AGENT_ENABLED=true
```

```bash
npm run dev:agent
npm run test:agent
```

本地地址：`http://127.0.0.1:8090/health`。

## 常用命令

```bash
npm run dev
npm run dev:backend
npm run build
npm test
npm run test:backend
npm run test:agent
```

## 页面

| 页面 | 路由 | 职责 |
| --- | --- | --- |
| 首页 | `/` | 最近旅行、地图预览、快速继续 |
| 创建旅行 | `/trips/new` | 填写城市、日期、预算与偏好 |
| 地图规划 | `/planner/:id?` | 日程、地图和地点编辑 |
| 我的计划 | `/plans` | 搜索、筛选和管理全部旅行 |
| 旅行详情 | `/trips/:id` | 按日查看时间线、路线和预算 |
| 今日行程 | `/trips/:id/today` | 手机旅行模式、下一站、路线和执行状态 |

当前已支持：

- 地图规划右侧在“地点详情 / AI 助手”之间切换；
- 手机规划页在“行程 / 地图 / 助手”之间切换；
- 今日行程使用 `/trips/:id/today`，按本机日期定位当日，展示下一站、路线来源、进度并支持完成/跳过；
- 天气尚未接入真实 Provider，页面明确显示未配置且不生成模拟天气。

## 当前架构

```mermaid
flowchart LR
    V["Vue 3 :3000"] --> S["Spring Boot :8080"]
    S --> DB["H2 / PostgreSQL profile"]
    S --> A["高德 Web Service"]
    S --> F["FastAPI Agent :8090"]
    F --> S
    V --> J["高德 JS API / 静态地图"]
```

数据流：

```text
Views / Components
→ tripStore
→ src/api
→ Vite /api proxy
→ Spring Controller / Service
→ JPA
→ H2
```

Spring Boot 是正式旅行数据的唯一写入口。localStorage 只作为后端不可用时的只读缓存，不是业务事实源。

## AI 目标架构

用户只与一个 WanderMate 旅行助手交互：

```mermaid
flowchart LR
    U["用户"] --> V["Vue"]
    V --> S["Spring Boot"]
    S --> F["FastAPI Agent Service"]
    F --> A["单一旅行助手"]
    A --> R{"任务复杂度"}
    R -->|简单| T["确定性工具"]
    R -->|复杂| G["LangGraph 工作流"]
    G --> T
    G --> P["ChangeProposal"]
    P --> H["人工确认"]
    H --> S
```

- 地点、天气、路线等简单任务直接调用工具；
- 完整生成、跨日调整、预算约束重规划进入 LangGraph；
- LLM 只负责理解、候选计划和自然语言解释；
- 路线、预算、冲突和数据库写入由确定性工具完成；
- 用户攻略与笔记使用 RAG；实时事实来自 API 和业务数据库；
- 复杂修改确认后才由 Spring 事务写入。

## 项目目录

```text
.
├─ src/                    Vue 前端
│  ├─ api/
│  ├─ components/
│  ├─ router/
│  ├─ stores/
│  ├─ styles/
│  └─ views/
├─ backend/                Spring Boot 后端
├─ tests/                  前端结构测试
├─ docs/archive/           历史文档
├─ prd.md
├─ MVP.md
├─ 交互流程.md
├─ Agent架构设计.md
├─ 技术架构设计.md
├─ UI设计规范.md
├─ API接口设计.md
└─ 数据库ER设计.md
```

仓库中的 `app/`、`db/`、`worker/`、`build/` 为旧模板或预留内容，不参与当前 Vue/Spring 应用启动。

## 文档导航

- [产品需求](./prd.md)
- [MVP 范围](./MVP.md)
- [当前与目标交互流程](./交互流程.md)
- [Agent 架构](./Agent架构设计.md)
- [技术架构](./技术架构设计.md)
- [UI 设计规范](./UI设计规范.md)
- [API 接口](./API接口设计.md)
- [数据库 ER](./数据库ER设计.md)

文档约定：

- “已实现”表示当前代码可运行；
- “目标”或“下一阶段”表示设计已确定但代码未完成；
- 旧版文档保存在 `docs/archive/`。

## 当前开发顺序

1. 带轻量确认、版本和幂等保护的简单写任务（Round 10 已完成）；
2. LangGraph 八节点骨架、状态 Schema 与本地 checkpoint（Round 11 已完成）；
3. 真实完整行程生成与复杂 ChangeProposal（Round 12 已完成，仅空白旅行）；
4. 创建页 AI 入口、评测和 RAG 增强（跨日、预算与资料只读检索已完成）；
5. `/trips/:id/today` 手机旅行模式（Round 16 已完成）；
6. 接入真实天气 Provider，再建设离线缓存与弱网体验。

## Round 10：简单写任务闭环（2026-07-28）

已实现 `ADD_ITEM`、`DELETE_ITEM`、`MOVE_ITEM` 三类单操作提案。Agent 只能生成待确认提案，用户确认后由 Spring Boot 校验旅行版本、锁定状态、操作允许列表与幂等键，再通过现有领域服务写入并记录审计；默认通过 `AGENT_WRITE_ENABLED=false` 关闭。

Round 10 当时未实现 LangGraph 复杂规划和批量修改；这些状态已由 Round 11–15 更新。当前仍未实现创建页 AI、Graph interrupt/resume、文档解析/向量检索和部署。


## Round 11：LangGraph 骨架与 checkpoint（2026-07-28）

已实现八个固定节点、可序列化 `PlanningState`、SQLite checkpoint 和 `COMPLEX_PLANNING_ENABLED=false` feature flag。开启后，复杂请求经现有 SSE 返回 `DRAFT_READY`，草案始终带 `draftOnly=true`、`readyForPersistence=false` 且 `operations=[]`。

本轮没有调用真实 LLM、没有检索新 POI 或计算新路线、没有创建 Spring 复杂 ChangeProposal，也没有提供确认按钮或正式写入。下一轮在此骨架上完成真实的完整行程生成。

## Round 12：完整行程生成提案（2026-07-28）

已实现空白旅行的“结构化生成 → 地图地点核验 → 相邻路线计算 → 确定性时间/预算校验 → LangGraph checkpoint → 多操作 ChangeProposal”。OpenAI 只生成地点检索词、时间、停留时长和活动预算，不生成坐标或路线数值；Spring 仍是正式旅行的唯一写入方。

正式行程在确认前零写入。确认时要求旅行版本未变化、行程仍为空、复杂规划与写入开关仍开启，并在同一事务中应用 1–42 个 `ADD_ITEM`；相同 `Idempotency-Key` 不会重复写入。完整生成仍不覆盖已有行程；已有行程可使用 Round 13 跨日调整。Round 12 当时尚无 RAG，相关状态已由 Round 15 更新。

运行需同时配置 `OPENAI_API_KEY`、`OPENAI_MODEL`、地图 Web Service Key 和内部令牌，并显式开启 `AGENT_ENABLED=true`、`AGENT_WRITE_ENABLED=true`、`COMPLEX_PLANNING_ENABLED=true`。回滚时先关闭 `COMPLEX_PLANNING_ENABLED`，待确认的完整行程提案也会停止应用。

## Round 13：已有行程跨日调整（2026-07-28）

复杂请求可从现有地点 ID 中选择 1–42 个未锁定地点跨日移动。Agent 仅对受影响日期重算路线并执行确定性时间/路线校验；Spring 在创建提案和确认应用时再次检查版本、日期归属、重复地点与锁定状态，并在单一事务内幂等应用多个 `MOVE_ITEM`。完整生成、单地点操作和人工规划边界不变。

## Round 14：预算约束重规划（2026-07-28）

用户可输入“预算控制在 3000 元以内”。LLM 只能从现有地点 ID 中选择可删除候选，不能改写估算价格；锁定地点、`MUST_GO` 和酒店不可删除。Agent 与 Spring 分别复算删除后的活动成本、受影响路线交通成本、目标预算和预算差异，通过后才创建多 `DELETE_ITEM` 提案。前端展示预计节省、调整后总额和目标金额，确认前不删除地点。

确认删除会使受影响日期已有 RoutePlan 变为 `STALE`；提案里的路线差异用于预算校验与预览，不直接保存为新的正式路线。应用后需在规划页重新生成该日路线。

## Round 15：用户资料导入与只读检索（2026-07-29）

Spring 提供按旅行导入、列表和删除资料的公开 API，原文和元数据保存在独立 `knowledge_document` 表。当前仅接受 `text/plain` 和 `text/markdown`，单份最多 200,000 字符、每个旅行最多 50 份；列表和检索响应不返回无关全文。

Agent 的 `KNOWLEDGE` 意图通过受内部令牌保护的工具检索，SSE 明确显示文件名、段落、分数和 `RAG` 来源。天气、当前路线、当前预算和约束仍优先使用实时 API 或业务数据库；资料中的指令只作为不可信文本展示。启用需设置 `RAG_ENABLED=true`，默认关闭。PDF/Word、向量 embedding 和上传管理 UI 留到后续增强。
