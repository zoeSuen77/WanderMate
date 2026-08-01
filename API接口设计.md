# WanderMate API 接口设计

> 版本：API v3.2
> 更新日期：2026-07-29
> 状态：旅行/地图 API、复杂提案、单 Agent、Spring SSE 与纯文本/Markdown 资料只读检索已实现；长期会话、revise 和文件解析待实现

## 1. 原则

- 浏览器只访问 Spring Boot `/api/v1`；
- Spring Boot 是正式业务数据的唯一写入口；
- POI、路线、天气和 LLM 密钥不暴露给浏览器；
- 复杂 AI 修改先生成 ChangeProposal，确认后事务写入；
- 路线、预算、冲突和版本结果由确定性服务产生；
- AI API 与现有旅行 CRUD 解耦，Agent 不直接访问业务数据库。

## 2. 本地地址

```text
Frontend:      http://localhost:3000
Spring Boot:   http://localhost:8080/api/v1
Agent Service: http://127.0.0.1:8090（健康检查与简单只读任务，仅服务端访问）
```

Vite 开发环境将 `/api` 代理到 Spring Boot。

## 3. 通用格式

- `Content-Type: application/json`
- ID：UUID 字符串
- 日期：`YYYY-MM-DD`
- 时间：ISO 8601，包含时区
- 金额：最小货币单位整数，默认 `CNY`
- 经纬度：API 对外注明坐标系；高德数据使用 GCJ-02
- 幂等写入：`Idempotency-Key` 请求头
- 版本修改：请求体或 `If-Match` 携带基线版本

当前 API 使用统一包裹：

```json
{
  "data": {},
  "message": null
}
```

目标错误格式：

```json
{
  "code": "TRIP_VERSION_CONFLICT",
  "message": "旅行已更新，请重新生成提案",
  "traceId": "uuid",
  "retryable": false,
  "details": {}
}
```

## 4. 当前已实现 API

### 4.1 用户

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/users/me` | 获取本地固定用户 |

### 4.2 旅行

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/trips?status=&query=` | 列表、状态筛选和搜索 |
| POST | `/trips` | 创建旅行与每日行程 |
| GET | `/trips/{tripId}` | 获取旅行 |
| PATCH | `/trips/{tripId}` | 更新旅行 |
| DELETE | `/trips/{tripId}` | 删除旅行 |
| GET | `/trips/{tripId}/overview` | 首页/详情聚合 |
| GET | `/trips/{tripId}/planner` | 规划页聚合 |
| GET | `/trips/{tripId}/days` | 每日行程 |

### 4.3 行程项

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| POST | `/trips/{tripId}/days/{dayId}/items` | 新增地点/行程项 |
| PATCH | `/trips/{tripId}/days/{dayId}/items/{itemId}` | 编辑行程项 |
| DELETE | `/trips/{tripId}/days/{dayId}/items/{itemId}` | 删除行程项 |
| PUT | `/trips/{tripId}/days/{dayId}/items/order` | 同日批量排序 |
| POST | `/trips/{tripId}/days/{dayId}/items/{itemId}/move` | 跨日移动 |
| POST | `/trips/{tripId}/days/{dayId}/items/{itemId}/complete` | 标记完成 |
| POST | `/trips/{tripId}/days/{dayId}/items/{itemId}/skip` | 标记跳过 |

影响路线的新增、编辑、删除、排序或移动会使旧路线变为 `STALE`。

### 4.4 地点与地图

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/places/search?query=` | 搜索已保存地点 |
| GET | `/map/config` | 获取浏览器地图显示配置 |
| GET | `/map/places/search?keyword=&city=` | 搜索地图 POI |
| POST | `/map/routes` | 通用路线计算 |

### 4.5 路线计划

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| POST | `/trips/{tripId}/days/{dayId}/route-plans/generate` | 生成并保存当日路线 |
| GET | `/trips/{tripId}/days/{dayId}/route-plans` | 查询路线历史 |
| POST | `/trips/{tripId}/days/{dayId}/route-plans/{routePlanId}/activate` | 兼容性校验通过后重新激活历史路线 |

路线响应包含 `activatable` 和 `activationBlockReason`。后端使用路线输入签名判断当前地点、时间和约束是否仍兼容；不兼容时返回 HTTP `409` 与错误码 `ROUTE_PLAN_INCOMPATIBLE`，不会修改当前有效路线。

### 4.6 AI 简单只读 SSE（已实现）

```http
POST /api/v1/trips/{tripId}/assistant/query
Accept: text/event-stream
```

请求：`{"message":"预算还剩多少","context":{"selectedDayId":"uuid"}}`。Spring 校验旅行后调用 Agent Service，并输出 `run.started`、`stage.changed`、`tool.completed`、`assistant.delta`、`run.completed`。该预览端点不创建长期会话、不写旅行，默认由 `AGENT_ENABLED=false` 关闭。

### 4.7 旅行资料（2026-07-29 已实现）

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| POST | `/trips/{tripId}/knowledge/documents` | 导入纯文本或 Markdown |
| GET | `/trips/{tripId}/knowledge/documents` | 列出元数据，不返回全文 |
| DELETE | `/trips/{tripId}/knowledge/documents/{documentId}` | 删除资料 |

导入请求为 JSON：`fileName`、可选 `title`、`mediaType` 和 `content`。`mediaType` 仅允许 `text/plain`、`text/markdown`；单份最多 200,000 字符，每个旅行最多 50 份。该能力默认由 `RAG_ENABLED=false` 关闭。

## 5. AI 完整会话 API（目标）

### 5.1 创建会话

```http
POST /api/v1/trips/{tripId}/assistant/conversations
```

响应：

```json
{
  "data": {
    "conversationId": "uuid",
    "tripId": "uuid",
    "tripVersion": 12
  }
}
```

### 5.2 发送消息并创建 run

```http
POST /api/v1/trips/{tripId}/assistant/messages
Idempotency-Key: uuid
```

```json
{
  "conversationId": "uuid",
  "message": "把第二天下午调轻松，预算不超过 500 元",
  "context": {
    "selectedDayId": "uuid",
    "selectedPlaceId": null,
    "currentPage": "planner"
  }
}
```

响应 `202 Accepted`：

```json
{
  "data": {
    "runId": "uuid",
    "conversationId": "uuid",
    "taskType": "COMPLEX_PLANNING",
    "status": "RUNNING"
  }
}
```

简单任务也创建可追踪 run，但无需启动完整 LangGraph。

### 5.3 订阅事件

```http
GET /api/v1/trips/{tripId}/assistant/runs/{runId}/events
Accept: text/event-stream
Last-Event-ID: 42
```

事件：

```text
run.started
stage.changed
assistant.delta
tool.started
tool.completed
proposal.ready
run.interrupted
run.completed
run.failed
```

示例：

```text
id: 42
event: stage.changed
data: {"stage":"VALIDATE_CONSTRAINTS","label":"检查时间与预算约束"}
```

### 5.4 查询 run

```http
GET /api/v1/trips/{tripId}/assistant/runs/{runId}
```

用于 SSE 重连、页面恢复和最终状态查询。

### 5.5 取消 run

```http
POST /api/v1/trips/{tripId}/assistant/runs/{runId}/cancel
```

取消只停止未完成流程；已确认且已提交的事务不能伪装撤回。

## 6. ChangeProposal API（简单与三类复杂提案已实现）

### 6.1 查询提案

```http
GET /api/v1/trips/{tripId}/assistant/proposals/{proposalId}
```

响应至少包含：

```json
{
  "data": {
    "proposalId": "uuid",
    "tripId": "uuid",
    "baseTripVersion": 12,
    "status": "PENDING_CONFIRMATION",
    "summary": "调整第二天下午并降低预算",
    "operations": [],
    "budgetDeltaMinor": -12000,
    "routeDelta": {},
    "conflicts": [],
    "warnings": [],
    "sources": []
  }
}
```

### 6.2 确认提案

```http
POST /api/v1/trips/{tripId}/assistant/proposals/{proposalId}/confirm
Idempotency-Key: uuid
```

```json
{
  "baseTripVersion": 12
}
```

Spring Boot 在同一事务中：

1. 检查提案状态与 trip 归属；
2. 比较当前版本；
3. 校验锁定项和操作 Schema；
4. 应用全部操作；
5. 标记受影响路线 `STALE`；
6. 写审计记录和新版本；
7. 返回最新 planner 聚合。

版本不一致返回 `409 TRIP_VERSION_CONFLICT`。

### 6.3 拒绝或继续修改

```http
POST /api/v1/trips/{tripId}/assistant/proposals/{proposalId}/reject
POST /api/v1/trips/{tripId}/assistant/proposals/{proposalId}/revise
```

`revise` 携带用户补充文本并创建新 run；旧提案保留为历史，不覆盖。

## 7. Spring 内部工具 API（部分已实现）

内部前缀：

```text
/internal/v1/agent
```

只允许 Agent Service 调用。当前接口必须携带 `X-WanderMate-Agent-Token`；未配置 `WANDERMATE_AGENT_INTERNAL_TOKEN` 时内部接口保持关闭。

### 7.1 内部工具

| 方法 | 路径 | 工具 | 状态 |
| --- | --- | --- | --- |
| GET | `/trips/{tripId}/context` | `get_trip_context` | 已实现 |
| GET | `/trips/{tripId}/budget` | `summarize_budget` | 已实现 |
| POST | `/constraints/check` | `check_constraints` | 已实现，检查当前正式行程 |
| POST | `/places/search` | `search_places` | 已实现 |
| POST | `/routes/calculate` | `calculate_route` | 已实现 |
| POST | `/knowledge/search` | `retrieve_user_documents` | 已实现，只读且返回来源片段 |
| POST | `/trips/{tripId}/proposals` | 创建单操作提案 | 已实现 |
| POST | `/trips/{tripId}/full-itinerary-proposals` | 创建空白旅行完整行程提案 | 已实现 |
| POST | `/trips/{tripId}/cross-day-proposals` | 创建已有行程跨日多移动提案 | 已实现 |
| POST | `/trips/{tripId}/budget-replan-proposals` | 创建已有行程多删除预算优化提案 | 已实现 |
| POST | `/routes/day` | `calculate_day_route` | 待实现 |
| POST | `/weather/query` | `get_weather` | 待实现 |

### 7.2 Agent Service 简单任务（已实现）

`POST http://127.0.0.1:8090/v1/tasks` 接收旅行和页面上下文。`KNOWLEDGE` 只读意图调用 Spring 内部检索并返回 `RAG` 来源；天气、路线、当前预算和约束意图优先使用正式工具。复杂规划默认返回 `UNSUPPORTED`；启用并配置 OpenAI 后，可走完整生成、跨日调整或预算重规划。浏览器不得直接调用该端点。

### 7.3 写入（简单与复杂提案已实现）

Agent 只创建提案，浏览器通过公开确认端点完成最终决定：

```http
POST /api/v1/trips/{tripId}/assistant/proposals/{proposalId}/confirm
Idempotency-Key: <unique-key>
```

当前只读请求必须带 service token，不接受 userId、SQL 或任意 URL。后续写入请求还必须带 tripVersion、runId、proposalId 和 idempotencyKey，并由 Spring 校验旅行归属。

## 8. 数据来源

工具结果统一返回：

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

- 当前旅行：`DATABASE`
- 地点/路线：`AMAP`
- 天气：`WEATHER_API`
- 用户攻略：`RAG`
- 无外部服务时的确定性结果：`ESTIMATE`

## 9. 状态码

| 状态 | 场景 |
| --- | --- |
| 200 | 查询或同步操作成功 |
| 201 | 资源创建成功 |
| 202 | Agent run 已接受 |
| 204 | 删除成功 |
| 400 | 参数或 Schema 错误 |
| 404 | 资源不存在或不属于当前用户 |
| 409 | 版本、状态或幂等冲突 |
| 422 | 需求/提案无法通过业务校验 |
| 429 | 外部供应商或模型限流 |
| 502 | 外部工具失败且无可用结果 |
| 503 | Agent/地图/天气服务不可用 |

## 10. 安全

- 真实 Key 只放环境变量；
- `/internal` 不暴露给浏览器；
- 上传资料在 P2 实现类型、大小、扫描与删除策略；
- RAG 文本被视为不可信资料，不能改变系统规则；
- 请求/响应日志脱敏；
- 工具设置允许列表、超时和有限重试；
- SSE 连接校验 trip 归属。

## 11. 兼容与实施顺序

已完成：保持现有旅行和地图接口兼容；加入 Conversation、AgentRun、ChangeProposal、ProposalOperation、IdempotencyRecord 和 AuditEvent 持久化结构；加入旅行上下文、预算汇总和当前约束检查内部只读工具；实现 `ADD_ITEM`、`DELETE_ITEM`、`MOVE_ITEM` 单操作提案的生成、查询、确认、拒绝、版本冲突、请求哈希幂等和审计。

后续顺序：

1. 增加完整 conversation/run/events API；
2. LangGraph 八节点、完整生成、跨日调整和预算重规划 ChangeProposal 已完成；继续实现 interrupt/resume；
3. 补齐内部地点/路线工具，再接天气和 RAG。

AI API 实施前，前端手动规划流程不依赖这些目标接口。

### 11.1 已实现的简单提案约束（2026-07-28）

- `AGENT_WRITE_ENABLED=false` 默认关闭创建和确认写提案。
- 一个简单提案仅允许一个 `ADD_ITEM`、`DELETE_ITEM` 或 `MOVE_ITEM` 操作。
- 删除和移动锁定项会被拒绝。
- 确认必须携带 `Idempotency-Key`；相同键和请求返回相同结果，不重复写入。
- 旅行版本变化时返回 `409 TRIP_VERSION_CONFLICT`，提案标记为 `CONFLICTED`。
- Agent 仅调用 Spring 内部提案接口，不直接连接业务数据库。

### 11.2 完整生成响应（2026-07-28 已实现）

复杂规划成功时 `run.completed.status=NEEDS_CONFIRMATION`，`data` 是正式提案响应，`operations` 为 1–42 个 `ADD_ITEM`。确认端点继续校验 feature flag、旅行版本和空白状态；相同幂等键不会重复应用。约束不通过的 checkpoint 草案不会被前端当作可确认提案。

### 11.3 预算重规划约束（2026-07-28 已实现）

- 内部创建端点接收 `baseTripVersion`、`targetBudgetMinor`、1–42 个 `removals`、`routeDelta` 和 `constraintReport`。
- 每个 removal 只能引用当前旅行中的既有地点；重复 ID、错误日期、锁定地点、`MUST_GO` 或 `HOTEL` 会被拒绝。
- `routeDelta.affectedDayNumbers` 必须与删除地点所在日期集合完全一致。
- Spring 独立复算当前活动成本、当前有效路线交通成本、删除金额、候选交通成本和候选总额；报告数值不一致或超过目标时返回校验错误。
- 成功响应包含负数 `budgetDeltaMinor` 和 `constraintReport`。确认时只允许同一提案内的 `DELETE_ITEM`，并再次校验版本、保护规则和幂等键。
- 确认删除后受影响日期旧路线变为 `STALE`；`routeDelta` 不自动成为正式 RoutePlan。
