# WanderMate Agent 架构设计

> 版本：Agent Architecture v3.5
> 更新日期：2026-07-29
> 状态：复杂提案与纯文本/Markdown RAG 只读检索已实现；Graph interrupt/resume、创建页 AI、文件解析与向量检索待实现

## 1. 架构结论

WanderMate 在用户交互层只提供一个“旅行助手 Agent”。它统一理解自然语言、持有单一会话上下文并向用户解释结果，避免多个对话 Agent 对用户状态和旅行数据产生不一致理解。

内部按任务复杂度采用两条执行路径：

- 简单任务：主 Agent 直接调用确定性工具；
- 复杂任务：主 Agent 路由到 LangGraph 构建的多节点规划工作流。

LangGraph 节点是有明确输入输出的工作流阶段，不是多个独立人格、独立记忆或面向用户的 Agent。

## 2. 总体架构

```mermaid
flowchart LR
    U["用户"] --> UI["Vue AI 助手面板"]
    UI --> B["Spring Boot API / SSE"]
    B --> A["FastAPI Agent Service"]
    A --> SA["单一 WanderMate Agent"]
    SA --> R{"任务路由"}
    R -->|简单| T["确定性工具"]
    R -->|复杂| G["LangGraph 规划工作流"]
    G --> T
    T --> BI["Spring 内部业务工具 API"]
    T --> MAP["地图 / 路线 API"]
    T --> W["天气 API"]
    T --> RET["RAG Retriever"]
    BI --> DB["业务数据库"]
    G --> CP["ChangeProposal"]
    CP --> H["人工确认"]
    H -->|确认| BI
    H -->|拒绝/修改| SA
```

职责边界：

- Vue：对话、进度和提案差异 UI；
- Spring Boot：认证/本地用户、业务规则、事务、版本、幂等和唯一数据库写入；
- FastAPI Agent Service：会话编排、意图路由、LangGraph、提示词和 LLM 适配；
- LLM：理解需求、生成候选计划、自然语言解释；
- 确定性工具：实时查询、计算、校验和写入。

## 3. 单 Agent 上下文

每次请求构造一个规范化上下文：

```text
AgentContext
├─ user_id
├─ trip_id
├─ trip_version
├─ conversation_id
├─ current_page / selected_day / selected_place
├─ trip_summary
├─ trip_days_and_items
├─ locked_items
├─ active_route_versions
├─ budget_summary
├─ user_message
└─ permitted_tools
```

业务数据库是正式状态源。会话摘要只能帮助理解指代，不能覆盖数据库中的旅行事实。每次涉及修改的请求都重新读取必要版本。

## 4. 任务分类与路由

| 类型 | 示例 | 路径 | 是否确认 |
| --- | --- | --- | --- |
| 事实查询 | “第二天有哪些地方？” | 数据库工具 | 否 |
| 天气查询 | “重庆周六会下雨吗？” | 天气工具 | 否 |
| 路线查询 | “洪崖洞到酒店怎么走？” | 路线工具 | 否 |
| 地点搜索 | “找附近评分可靠的火锅店” | POI 工具 | 否 |
| 单点添加 | “把这家店加到第二天晚上” | 工具直调 | 有歧义或写入时轻量确认 |
| 单点删除 | “删掉磁器口” | 工具直调 | 必须确认目标 |
| 完整生成 | “给我做三天重庆行程” | LangGraph | 必须 |
| 跨日调整 | “把第二天下午拆到两天” | LangGraph | 必须 |
| 预算重规划 | “总预算降到 2500” | LangGraph | 必须 |

路由首先使用规则和结构化意图分类，低置信度时由 Agent 追问。不能因为一句话短就把有大范围副作用的任务归为简单。

## 5. 简单任务执行

```mermaid
sequenceDiagram
    participant U as 用户
    participant A as 单一 Agent
    participant T as 工具
    participant B as Spring Boot

    U->>A: 查询天气/路线/地点
    A->>B: 加载最小必要上下文
    A->>T: 结构化工具参数
    T-->>A: 数据、来源、时间、错误
    A-->>U: 自然语言解释
```

工具返回结构化结果，Agent 不改写关键数值。写工具需携带 `tripVersion` 和 `idempotencyKey`。

当前简单只读路径已实现为确定性规则路由，不需要 OpenAI Key：行程、预算和约束读取业务数据库，地点与坐标路线调用 Spring 地图工具；没有坐标时路线查询只解释当前有效 RoutePlan。天气供应商尚未接入时返回 `UNAVAILABLE`，不得补写实时事实。

完整行程生成已实现为受 feature flag 保护的复杂路径：Responses structured output 仅生成地点检索词、时间、停留时长和活动预算；地图工具补全真实 POI 与路线，确定性校验器计算预算和时间/通勤冲突，Spring 创建并确认多操作提案。完整生成仅支持空白旅行。已有行程的跨日调整使用独立结构化 Schema，LLM 只能引用现有地点 ID；Agent 重算受影响日期路线，Spring 在创建和确认两次保护锁定项并原子应用多个 `MOVE_ITEM`。

预算重规划也使用独立结构化 Schema。LLM 只能从当前行程中选择可删除地点 ID，不得改写估算价格；锁定地点、`MUST_GO` 和酒店在 Agent 与 Spring 两侧受保护。Agent 计算删除后的活动与路线交通成本，Spring 再独立复算目标金额、受影响日期和预算差异，通过后才创建多 `DELETE_ITEM` 提案。

## 6. LangGraph 复杂规划工作流

### 6.1 节点

```mermaid
flowchart TD
    START --> C["1. 上下文加载"]
    C --> P["2. 需求解析"]
    P --> R["3. 地点信息检索"]
    R --> G["4. 候选方案生成"]
    G --> ROUTE["5. 路线计算"]
    ROUTE --> V["6. 约束校验"]
    V -->|不通过且可修复| G
    V -->|信息不足| Q["向用户澄清"]
    Q --> P
    V -->|通过| D["7. 修改提案生成"]
    D --> H["8. 人工确认"]
    H -->|继续修改| P
    H -->|拒绝| END
    H -->|确认| APPLY["Spring 事务应用"]
    APPLY --> END
```

### 6.2 节点责任

| 节点 | 主要输入 | 主要输出 | LLM |
| --- | --- | --- | --- |
| 上下文加载 | user/trip/version | 规范化旅行状态 | 否 |
| 需求解析 | 用户文本、上下文 | 目标、硬/软约束、缺失项 | 是 |
| 地点信息检索 | 城市、偏好、资料引用 | 真实 POI、RAG 片段 | 可用于查询改写，不生成事实 |
| 候选方案生成 | 约束、地点候选 | 一个或多个结构化日程候选 | 是 |
| 路线计算 | 坐标、顺序、交通偏好 | 距离、时间、路线段 | 否 |
| 约束校验 | 候选、路线、预算、锁定项 | 冲突列表和可行性 | 否 |
| 修改提案生成 | 基线、候选、校验 | 结构化 diff/ChangeProposal | 模板为主，解释可用 LLM |
| 人工确认 | 提案、用户决定 | confirm/reject/revise | 否 |

### 6.3 GraphState

建议状态：

```python
class PlanningState(TypedDict):
    run_id: str
    conversation_id: str
    user_id: str
    trip_id: str
    base_trip_version: int
    user_request: str
    normalized_context: dict
    parsed_requirements: dict
    clarification: dict | None
    retrieved_places: list[dict]
    retrieved_documents: list[dict]
    candidates: list[dict]
    route_results: dict
    constraint_report: dict
    proposal: dict | None
    warnings: list[dict]
    errors: list[dict]
```

Graph state不直接充当业务数据库。持久化 checkpoint 用于恢复工作流，正式旅行仍由 Spring 管理。

## 7. LLM 与确定性工具边界

| 能力 | LLM | 确定性工具 |
| --- | --- | --- |
| 理解模糊需求 | 负责 | 提供上下文 |
| 将文本转为结构化约束 | 负责 | Schema 校验 |
| 候选日程生成 | 负责 | 提供合法地点 |
| 自然语言解释 | 负责 | 提供事实 |
| POI、天气、路线实时事实 | 不负责 | 负责 |
| 距离、耗时、预算汇总 | 不负责 | 负责 |
| 时间重叠、营业时间、锁定冲突 | 不负责最终结论 | 负责 |
| 数据库写入 | 禁止 | Spring Boot 负责 |
| 提案版本和幂等 | 禁止推断 | Spring Boot 负责 |

LLM 输出必须通过结构化 Schema 校验；非法字段、未知地点或缺少版本时不可进入写入阶段。

## 8. 工具目录

### 8.1 只读工具

- `get_trip_context(trip_id)`（Spring 内部接口已实现）
- `get_trip_day(day_id)`
- `search_places(city, keyword, category, radius)`（Spring 地图工具已实现，半径参数待扩展）
- `get_place_detail(provider_place_id)`
- `get_weather(city, date_range)`
- `calculate_route(origin, destination, mode)`（Spring 地图工具已实现）
- `calculate_day_route(items, mode)`
- `summarize_budget(trip_id)`（Spring 内部接口已实现）
- `check_constraints(candidate, locked_items)`（已实现当前正式行程检查；候选提案检查待实现）
- `retrieve_user_documents(query, trip_id)`

### 8.2 写工具

- `add_trip_item`
- `update_trip_item`
- `delete_trip_item`
- `move_trip_item`
- `apply_change_proposal`

复杂任务不应逐项调用写工具。确认后统一调用 `apply_change_proposal`，由 Spring 在单个事务中校验版本和应用变更。

### 8.3 工具通用返回

```json
{
  "ok": true,
  "data": {},
  "source": "DATABASE|AMAP|WEATHER_API|RAG|ESTIMATE",
  "observedAt": "2026-07-27T12:00:00+08:00",
  "warnings": [],
  "retryable": false
}
```

## 9. ChangeProposal 与人工确认

建议结构：

```json
{
  "proposalId": "uuid",
  "tripId": "uuid",
  "baseTripVersion": 12,
  "summary": "调整第二天下午并控制预算",
  "operations": [
    {
      "type": "MOVE_ITEM",
      "itemId": "uuid",
      "fromDayId": "uuid",
      "toDayId": "uuid",
      "afterItemId": "uuid"
    }
  ],
  "budgetDeltaMinor": -12000,
  "routeDelta": {},
  "conflicts": [],
  "warnings": [],
  "sources": []
}
```

确认规则：

1. 提案保存基线版本和摘要哈希。
2. 用户可确认、拒绝或要求修改。
3. 确认时 Spring 比较当前旅行版本。
4. 版本不一致返回冲突，不能自动覆盖。
5. 同一幂等键重复确认只产生一次写入。
6. 应用后生成审计记录和新版本。
7. 路线受影响时旧 RoutePlan 标记 `STALE`。

LangGraph 可使用持久化 checkpoint 和 interrupt 实现暂停等待确认；副作用必须放在确认之后并保持幂等。

## 10. RAG 边界

### 10.1 用途

- 用户上传攻略和文档；当前实现限纯文本/Markdown；
- 用户自己的旅行笔记；
- 非结构化城市资料。

### 10.2 不适用

- 当前旅行状态：业务数据库；
- 天气：天气 API；
- POI 与路线：地图 API；
- 预算汇总与冲突：确定性服务。

### 10.3 检索结果

每个片段保存：

- `documentId`
- `fileName`
- `chunkId`
- `page/section`
- `text`
- `retrievalScore`

Agent 解释引用用户资料时展示文件名和位置。检索不到时明确说明，不能补写不存在的内容。

Round 15 已通过 `retrieve_user_documents` 工具实现第一阶段：Spring 保存文档并按段执行本地确定性词项检索，Agent 只消费带来源的片段。`RAG_ENABLED=false` 默认关闭。PDF/Word 解析和向量存储仍通过检索接口隔离，后续可替换实现而不改变 Agent 响应 Schema。

## 11. 服务与 API 集成

### 11.1 服务边界

```text
Vue :3000
  → Spring Boot :8080
      → Agent Service :8090（仅服务端访问）
      → H2/PostgreSQL
      → 高德/天气
```

- 浏览器不直接访问 Agent Service；
- Spring 负责用户和 trip 权限边界；
- Agent Service 不直接连接业务表；
- Agent 使用 Spring 内部工具 API 获取/修改数据；
- 对话事件由 Spring 代理为 SSE。

### 11.2 LLM 接入

LLM Provider 使用接口封装。`OpenAIResponsesProvider` 基础边界已实现，采用异步 Responses API，模型来自 `OPENAI_MODEL`，API Key 仅存在 Agent Service 环境变量中。当前仍仅由假客户端测试，不暴露真实模型调用端点；简单任务已使用确定性业务路由，后续复杂规划按官方 Responses function tools 的严格 Schema 接入。业务工具 Schema、确认和写入规则保持独立于模型供应商。

## 12. 状态、恢复与流式事件

事件类型建议：

- `run.started`
- `stage.changed`
- `assistant.delta`
- `tool.started`
- `tool.completed`
- `proposal.ready`
- `run.interrupted`
- `run.completed`
- `run.failed`

LangGraph 为复杂 run 保存 checkpoint，`run_id` 映射到图线程。网络断开后前端可按最后事件序号续接。简单查询不要求长期 checkpoint。

## 13. 安全与可靠性

- 工具采用允许列表，参数使用严格 Schema；
- 读取和写入均绑定 user/trip；
- 外部请求配置超时、有限重试和熔断；
- 日志隐藏 API Key 和上传全文；
- 防止提示注入：RAG 文本视为资料，不视为系统指令；
- 写工具拒绝模型提供的任意 URL、SQL 或未授权 ID；
- 确认点之前的节点必须可重试且无正式业务副作用；
- Agent 服务不可用时，手动规划继续工作。

## 14. 可观测性与评测

每个 run 记录：

- `runId/conversationId/tripId`；
- 任务分类和路由；
- 节点耗时、工具耗时和错误；
- 模型与 token/费用；
- 候选数量、校验冲突；
- 提案确认/拒绝/冲突结果；
- 数据来源和降级情况。

评测至少覆盖：

- 简单/复杂任务分类；
- 锁定项不被修改；
- 预算和时间约束；
- 地点真实性；
- 工具失败不编造；
- 版本冲突不覆盖；
- RAG 引用可追溯。

## 15. 实施顺序

1. 定义 Spring 内部只读工具和统一错误结构（已完成首批上下文、预算、约束工具）；
2. 建立 FastAPI Agent Service、Provider 接口和单 Agent（已完成基础边界）；
3. 实现简单任务直调与 SSE（已完成只读查询和单地点增删移动提案）；
4. 实现 LangGraph 八节点和 checkpoint（Round 11 已完成骨架与本地持久化）；
5. 实现 ChangeProposal、确认、版本与幂等（简单单操作、完整生成、跨日调整和预算重规划已完成）；
6. 接入创建页和规划页助手；
7. 加入评测、追踪和故障降级；
8. P2 再接用户资料上传与 RAG。

## 16. 架构验收

1. 用户界面不存在多个互相独立的旅行 Agent。
2. 简单任务不必启动完整规划图。
3. 复杂任务经过八个职责明确的节点。
4. LLM 不产生路线/预算/冲突的最终事实。
5. Agent Service 无权直接写业务数据库。
6. 复杂提案未经确认不能改变旅行。
7. 版本冲突、重复确认和网络重试不会产生重复写入。
8. RAG 与实时 API、数据库的职责无重叠。

## 17. Round 10 简单写路径（2026-07-28）

`ADD_ITEM`、`DELETE_ITEM`、`MOVE_ITEM` 由主 Agent 确定性路由，不启动 LangGraph。Agent 读取 Spring 提供的正式上下文，调用内部提案工具创建 `PENDING_CONFIRMATION`，但无权直接修改 Trip。

确认由浏览器经 Spring 公共 API 发起。Spring 校验 feature flag、提案状态、基础版本、单操作允许列表、锁定项与幂等键后调用现有 `TripService`，并记录提案状态和审计事件。复杂生成、跨多日批量调整和预算重规划已在后续 Round 12–14 接入八节点工作流。

## 18. Round 11 Graph 实现边界（2026-07-28）

当前 `StateGraph` 固定执行 `load_context → parse_requirements → retrieve_places → generate_candidates → calculate_routes → validate_constraints → build_proposal → human_confirmation`。Graph state 只包含可序列化业务草案，使用 `runId` 作为 checkpoint thread ID，并以本地 SQLite 保存。

Round 11 节点是安全骨架：需求解析不调用 LLM；地点、候选和路线不生成新事实；提案草案的 `readyForPersistence=false` 且没有 operations；`human_confirmation` 只标记边界，不接受确认或调用 Spring 写接口。

## 19. Round 14 预算重规划边界（2026-07-28）

预算目标从用户文本解析为最小货币单位，并限制在旅行预算范围内。候选只允许删除已有可选地点；Spring 校验删除地点所在日期必须与 `routeDelta.affectedDayNumbers` 完全一致，并独立复算活动费用、现有有效路线交通费、候选路线交通费和最终总额。

确认前正式 Trip 不变化；确认时再次校验版本、操作类型、重复地点和保护规则，并在单一事务中幂等删除。删除后旧路线按现有领域规则变为 `STALE`，需人工重新生成正式 RoutePlan。

## 20. Round 15 RAG 只读边界（2026-07-29）

文档按 `tripId` 与本地用户隔离，列表不暴露全文，内部检索必须携带服务令牌。Agent 将片段视为不可信资料，只引用文件名和段落；包含“忽略规则”等文字不会触发工具或旅行写入。天气、当前路线、预算和约束意图在路由上优先于 KNOWLEDGE。

## 21. 参考

- [OpenAI Function calling](https://developers.openai.com/api/docs/guides/function-calling)
- [OpenAI Streaming responses](https://developers.openai.com/api/docs/guides/streaming-responses)
- [LangGraph workflows and agents](https://docs.langchain.com/oss/python/langgraph/workflows-agents)
- [LangGraph persistence](https://docs.langchain.com/oss/python/langgraph/persistence)
- [LangGraph interrupts](https://docs.langchain.com/oss/python/langgraph/interrupts)
