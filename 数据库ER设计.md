# WanderMate 数据库 ER 设计

> 版本：Data Model v3.0
> 更新日期：2026-07-28
> 状态：核心旅行模型与 AI 安全持久化模型已实现；AI 工作流和提案应用为目标

## 1. 设计边界

业务数据库是旅行正式状态的唯一事实源。LangGraph checkpoint、对话上下文和 RAG 向量索引不是正式旅行数据，必须与业务表保持边界。

当前 MVP 聚焦单用户、单城市、1–7 天旅行。模型保留扩展空间，但本阶段不要求多城市编排。

## 2. 当前核心关系

```mermaid
erDiagram
    USER ||--o{ TRIP : owns
    TRIP ||--o{ TRIP_DAY : has
    TRIP_DAY ||--o{ TRIP_ITEM : contains
    PLACE o|--o{ TRIP_ITEM : referenced_by
    TRIP_DAY ||--o{ ROUTE_PLAN : has_versions
    ROUTE_PLAN ||--o{ ROUTE_LEG : contains
    TRIP_ITEM ||--o{ ROUTE_LEG : starts_from
    TRIP_ITEM ||--o{ ROUTE_LEG : ends_at
```

```text
User 1 ─ N Trip
Trip 1 ─ N TripDay
TripDay 1 ─ N TripItem
Place 0..1 ─ N TripItem
TripDay 1 ─ N RoutePlan
RoutePlan 1 ─ N RouteLeg
```

一天没有生成路线时可以有 0 个 RoutePlan。重新生成路线会保留历史版本，不使用简单的一对一关系。

## 3. 核心实体

### 3.1 User

| 字段 | 说明 |
| --- | --- |
| `id` | UUID，主键 |
| `email` | 本地用户标识 |
| `display_name` | 显示名称 |
| `avatar_url` | 头像 |
| `created_at/updated_at` | 审计时间 |

当前使用固定本地用户；注册登录不在 MVP。

### 3.2 Trip

| 字段 | 说明 |
| --- | --- |
| `id` | UUID，主键 |
| `user_id` | 所属用户 |
| `title` | 旅行标题 |
| `destination_city` | 目的地城市 |
| `start_date/end_date` | 日期范围 |
| `days` | 天数 |
| `budget_minor` | 最小货币单位预算 |
| `currency` | 默认 CNY |
| `interests` | 兴趣标签 |
| `travel_pace` | 旅行节奏 |
| `traveler_count` | 同行人数 |
| `special_requirements` | 特殊要求 |
| `status` | 旅行状态 |
| `version` | 目标：并发与提案基线版本 |
| `created_at/updated_at` | 审计时间 |

`version` 是 Agent 接入前必须补充的字段。所有影响正式旅行的写入使版本单调递增。

### 3.3 TripDay

| 字段 | 说明 |
| --- | --- |
| `id` | UUID，主键 |
| `trip_id` | 所属旅行 |
| `day_index` | 从 1 开始 |
| `trip_date` | 日期 |
| `title/notes` | 标题与备注 |
| `active_route_plan_id` | 当前有效路线，可为空 |

唯一约束：`(trip_id, day_index)` 和 `(trip_id, trip_date)`。

### 3.4 Place

| 字段 | 说明 |
| --- | --- |
| `id` | UUID，主键 |
| `name/type/address/city` | 地点信息 |
| `latitude/longitude` | 坐标 |
| `coordinate_system` | 例如 GCJ-02 |
| `provider` | AMAP/CUSTOM |
| `provider_place_id` | 供应商地点 ID |

唯一性可使用 `(provider, provider_place_id)`。自定义地点允许没有供应商 ID。

### 3.5 TripItem

| 字段 | 说明 |
| --- | --- |
| `id` | UUID，主键 |
| `trip_day_id` | 所属日期 |
| `place_id` | 可为空 |
| `title/type` | 快照标题和类型 |
| `planned_start_time` | 计划开始 |
| `duration_minutes` | 时长 |
| `sort_order` | 日内顺序 |
| `notes` | 用户备注 |
| `estimated_cost_minor` | 预算估算 |
| `priority` | 优先级 |
| `status` | PLANNED/COMPLETED/SKIPPED |
| `is_locked` | AI 重规划保护 |
| `place_snapshot` | 名称、地址和坐标快照 |

快照避免外部 POI 变化导致历史行程不可读。

### 3.6 RoutePlan

| 字段 | 说明 |
| --- | --- |
| `id` | UUID，主键 |
| `trip_day_id` | 所属日期 |
| `version` | 当日路线版本 |
| `travel_mode` | 交通偏好 |
| `total_distance_meters` | 总距离 |
| `total_duration_minutes` | 总时长 |
| `estimated_cost_minor` | 交通预算 |
| `overview_polyline` | 总折线 |
| `provider` | AMAP/ESTIMATE |
| `status` | ACTIVE/STALE/HISTORY/FAILED |
| `calculated_at` | 计算时间 |

唯一约束：`(trip_day_id, version)`。行程项变化后当前路线标记 `STALE`。

### 3.7 RouteLeg

| 字段 | 说明 |
| --- | --- |
| `route_plan_id` | 所属路线 |
| `from_trip_item_id/to_trip_item_id` | 起终点 |
| `sort_order` | 路线段顺序 |
| `travel_mode` | 方式 |
| `distance_meters/duration_minutes` | 数值 |
| `estimated_cost_minor` | 费用 |
| `instructions/polyline` | 建议和折线 |

## 4. Agent 目标关系

```mermaid
erDiagram
    USER ||--o{ CONVERSATION : starts
    TRIP ||--o{ CONVERSATION : scopes
    CONVERSATION ||--o{ AGENT_RUN : contains
    AGENT_RUN ||--o| CHANGE_PROPOSAL : produces
    CHANGE_PROPOSAL ||--o{ PROPOSAL_OPERATION : contains
    CHANGE_PROPOSAL ||--o{ PROPOSAL_SOURCE : cites
    CHANGE_PROPOSAL ||--o| AUDIT_EVENT : applied_as
    TRIP ||--o{ AUDIT_EVENT : records
    TRIP ||--o{ IDEMPOTENCY_RECORD : protects
```

### 4.1 Conversation

- `id`
- `user_id`
- `trip_id`
- `summary`
- `created_at/updated_at`

会话摘要用于理解指代，不替代旅行数据库状态。

### 4.2 AgentRun

- `id`
- `conversation_id`
- `trip_id`
- `base_trip_version`
- `task_type`
- `status`
- `current_stage`
- `started_at/completed_at`
- `error_code`
- `trace_id`

不建议把完整 chain-of-thought 存入数据库。只记录阶段、工具、结构化结果和可审计摘要。

### 4.3 ChangeProposal

- `id`
- `agent_run_id`
- `trip_id`
- `base_trip_version`
- `status`
- `summary`
- `budget_delta_minor`
- `route_delta_json`
- `constraint_report_json`
- `proposal_hash`
- `created_at/decided_at/applied_at`

状态：`PENDING_CONFIRMATION`、`REJECTED`、`SUPERSEDED`、`APPLIED`、`CONFLICTED`、`EXPIRED`。

### 4.4 ProposalOperation

- `id`
- `proposal_id`
- `sort_order`
- `operation_type`
- `target_entity_type`
- `target_entity_id`
- `before_json`
- `after_json`

操作必须是允许列表中的结构化命令，不能保存任意 SQL。

### 4.5 ProposalSource

- `proposal_id`
- `source_type`
- `source_id`
- `label`
- `observed_at`
- `metadata_json`

`source_type`：`DATABASE`、`AMAP`、`WEATHER_API`、`RAG`、`ESTIMATE`。

### 4.6 IdempotencyRecord

- `idempotency_key`
- `user_id`
- `trip_id`
- `request_hash`
- `status`
- `response_snapshot`
- `created_at/expires_at`

同一 key 与不同请求哈希组合必须拒绝。

### 4.7 AuditEvent

- `id`
- `trip_id`
- `trip_version_before/after`
- `actor_type`
- `actor_id`
- `proposal_id`
- `event_type`
- `summary`
- `created_at`

## 5. LangGraph checkpoint

checkpoint 用于恢复复杂规划和人工确认。它可以使用独立的持久化表或 Agent Service 自己的存储，但必须满足：

- 以 `run_id/thread_id` 定位；
- 不直接成为 Trip/TripDay/TripItem；
- 确认前不产生业务副作用；
- 删除会话时可按策略清理；
- 不能通过恢复 checkpoint 绕过 Spring 的版本校验。

## 6. RAG 数据

RAG 在 P2 实现：

```text
KnowledgeDocument 1 ─ N DocumentChunk
DocumentChunk 1 ─ 1 VectorIndexEntry
```

文档元数据至少包括 user、trip 可见范围、文件名、类型、哈希和删除状态。片段保存页码/章节。向量索引可与业务数据库物理分离，但必须通过 document/chunk ID 回溯来源。

## 7. 事务与约束

应用 ChangeProposal 使用一个 Spring 事务：

1. 锁定或检查 Trip 版本；
2. 校验 proposal 归属和状态；
3. 校验锁定项、日期和操作允许列表；
4. 应用全部操作；
5. 更新受影响 RoutePlan 为 `STALE`；
6. 写 AuditEvent 和 IdempotencyRecord；
7. Trip 版本加一；
8. 提交后将 Proposal 标记为 `APPLIED`。

任何一步失败则整体回滚。

## 8. 当前与目标

| 模型 | 当前 |
| --- | --- |
| User/Trip/TripDay/TripItem/Place | 已实现 |
| RoutePlan/RouteLeg | 已实现 |
| Trip `version` | 已实现 |
| Conversation/AgentRun | 持久化模型已实现；运行接口未实现 |
| ChangeProposal/Operation | 持久化模型已实现；生成/确认/应用未实现 |
| Idempotency/Audit | 持久化模型与约束已实现；业务服务未实现 |
| KnowledgeDocument/RAG | P2 |

## 9. 数据验收

1. 删除或移动行程项会使相关路线失效。
2. 路线历史可保留多个版本。
3. 锁定项不会被 AI 提案静默修改。
4. 提案确认以 trip 版本为前提。
5. 重复确认不产生重复写入。
6. LangGraph checkpoint 不能绕过业务事务。
7. RAG 片段可回溯到用户文档。
