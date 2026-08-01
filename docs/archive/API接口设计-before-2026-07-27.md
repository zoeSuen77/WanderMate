# WanderMate API 接口设计

> 文档状态：设计稿，尚未实现。
> 适用范围：当前 Vue 3 前端原型与后续 Spring Boot 业务后端。
> 设计原则：前端不直接访问数据库、地图或 LLM；重要的 AI 修改必须先生成提案，用户确认后再写入正式行程。

## 1. 总体架构

```mermaid
flowchart LR
    A["Vue 3 Web App"] -->|HTTPS / JSON| B["Spring Boot API"]
    B --> C["PostgreSQL"]
    B --> D["Map / POI Provider"]
    B --> E["Route Planner"]
    B --> F["FastAPI AI Service"]
    F --> G["LLM / LangGraph"]
    F --> E
```

### 1.1 服务职责

| 服务 | 职责 |
| --- | --- |
| Vue 3 Web App | 页面渲染、表单、用户确认和交互状态 |
| Spring Boot API | 用户、旅行、城市、每日行程、地点、预算和权限 |
| Route Planner | 日内分组、路线排序、通勤时间与路线段生成 |
| FastAPI AI Service | 理解自然语言、读取旅行上下文、生成可确认的变更提案 |
| PostgreSQL | 持久化业务数据、路线版本、变更记录和用户记忆 |

## 2. 数据关系建议

原始数据关系可以作为 MVP 骨架，但建议补充 `TripCity → TripDay` 关系，并将 `TripDay → RoutePlan` 设计为可版本化的一对多。

```mermaid
erDiagram
    USER ||--o{ TRIP : owns
    TRIP ||--o{ TRIP_CITY : contains
    TRIP ||--o{ TRIP_DAY : contains
    TRIP_CITY ||--o{ TRIP_DAY : schedules
    TRIP_DAY ||--o{ TRIP_ITEM : contains
    PLACE ||--o{ TRIP_ITEM : referenced_by
    TRIP_DAY ||--o{ ROUTE_PLAN : versions
    ROUTE_PLAN ||--o{ ROUTE_LEG : contains
    TRIP_ITEM ||--o{ ROUTE_LEG : connects
```

### 2.1 关键调整

1. `trip_day.trip_city_id` 用于表示当天主要所在城市，支持多城旅行。
2. `trip_item.place_id` 允许为空，因为行程项目也可能是自由时间、城际交通或备注。
3. `TripDay 1:N RoutePlan`，便于保留重新规划的历史版本。
4. `trip_day.active_route_plan_id` 指向当前正式使用的路线。
5. `RouteLeg` 保存相邻行程项之间的步行、公交或驾车路线。
6. `trip_item.sort_order` 保存日内顺序，并对 `(trip_day_id, sort_order)` 建立唯一约束。

## 3. 通用约定

### 3.1 基础地址

```text
/api/v1
```

本地开发建议：

```text
Frontend: http://localhost:3000
Backend:  http://localhost:8080/api/v1
```

### 3.2 数据格式

- Content-Type：`application/json`
- ID：UUID 字符串
- 时间：ISO 8601，例如 `2026-08-12T09:30:00+08:00`
- 日期：`YYYY-MM-DD`
- 金额：最小货币单位整数，如人民币分，避免浮点误差
- 币种：ISO 4217，例如 `CNY`、`JPY`
- 经纬度：WGS84

### 3.3 请求头

```http
Authorization: Bearer <access_token>
X-Request-Id: <uuid>
Idempotency-Key: <uuid>
```

`Idempotency-Key` 建议用于创建旅行、生成路线、确认 AI 提案等不可重复执行的操作。

### 3.4 成功响应

单条数据：

```json
{
  "data": {
    "id": "trip_uuid",
    "title": "山城食光漫游"
  }
}
```

列表数据：

```json
{
  "data": [],
  "page": {
    "cursor": null,
    "nextCursor": "next_cursor",
    "hasMore": true
  }
}
```

### 3.5 错误响应

```json
{
  "error": {
    "code": "TRIP_NOT_FOUND",
    "message": "旅行计划不存在",
    "details": [],
    "requestId": "request_uuid"
  }
}
```

建议状态码：

| HTTP | 场景 |
| --- | --- |
| 200 | 查询或修改成功 |
| 201 | 创建成功 |
| 202 | 路线规划或 AI 任务已接收 |
| 204 | 删除成功 |
| 400 | 请求格式错误 |
| 401 | 未登录或 Token 失效 |
| 403 | 无权访问该旅行 |
| 404 | 资源不存在 |
| 409 | 版本冲突、重复确认或顺序冲突 |
| 422 | 业务校验失败 |
| 429 | 地图、AI 或用户请求超限 |
| 500 | 内部错误 |

## 4. P0：用户与认证接口

| Method | Path | 说明 |
| --- | --- | --- |
| POST | `/auth/register` | 注册 |
| POST | `/auth/login` | 登录 |
| POST | `/auth/refresh` | 刷新 Access Token |
| POST | `/auth/logout` | 退出登录 |
| GET | `/users/me` | 获取当前用户 |
| PATCH | `/users/me` | 修改昵称、头像和默认偏好 |
| DELETE | `/users/me` | 注销用户并进入数据删除流程 |

如果第一版仅个人 localhost 使用，可以暂时使用固定本地用户，但业务表仍保留 `user_id`。

## 5. P0：旅行计划接口

| Method | Path | 说明 |
| --- | --- | --- |
| GET | `/trips` | 分页查询当前用户的旅行 |
| POST | `/trips` | 创建旅行 |
| GET | `/trips/{tripId}` | 获取旅行基础信息 |
| PATCH | `/trips/{tripId}` | 修改标题、日期、预算、节奏和状态 |
| DELETE | `/trips/{tripId}` | 软删除旅行 |
| GET | `/trips/{tripId}/overview` | 首页/详情页聚合摘要 |
| GET | `/trips/{tripId}/planner` | 规划页聚合数据 |

### 5.1 查询参数

```http
GET /api/v1/trips?status=PLANNING&query=重庆&cursor=xxx&limit=20
```

| 参数 | 说明 |
| --- | --- |
| `status` | `DRAFT` / `PLANNING` / `UPCOMING` / `IN_PROGRESS` / `COMPLETED` / `ARCHIVED` |
| `query` | 按标题或城市搜索 |
| `cursor` | 游标分页 |
| `limit` | 默认 20，最大 100 |

### 5.2 创建旅行

```http
POST /api/v1/trips
```

```json
{
  "title": "重庆五日游",
  "startDate": "2026-08-12",
  "dayCount": 5,
  "budget": {
    "amount": 480000,
    "currency": "CNY"
  },
  "pace": "BALANCED",
  "travelerCount": 2,
  "interestTags": ["HISTORY", "FOOD", "CITY_WALK"],
  "specialRequirements": "少爬坡，每天不早于 09:00 出发",
  "cities": [
    {
      "cityName": "重庆",
      "countryCode": "CN",
      "arrivalDate": "2026-08-12",
      "departureDate": "2026-08-16",
      "sortOrder": 1
    }
  ]
}
```

响应 `201 Created`：

```json
{
  "data": {
    "id": "trip_uuid",
    "title": "重庆五日游",
    "status": "DRAFT",
    "version": 1,
    "createdAt": "2026-07-17T10:00:00+08:00"
  }
}
```

## 6. P0：旅行城市接口

| Method | Path | 说明 |
| --- | --- | --- |
| GET | `/trips/{tripId}/cities` | 查询旅行城市 |
| POST | `/trips/{tripId}/cities` | 添加城市 |
| PATCH | `/trips/{tripId}/cities/{tripCityId}` | 修改停留日期和顺序 |
| DELETE | `/trips/{tripId}/cities/{tripCityId}` | 删除城市 |
| PUT | `/trips/{tripId}/cities/order` | 批量调整城市顺序 |

删除城市时，如果存在关联 `TripDay`，返回 `409 CITY_HAS_DAYS`，不进行级联删除。

## 7. P0：每日行程接口

| Method | Path | 说明 |
| --- | --- | --- |
| GET | `/trips/{tripId}/days` | 查询全部日程 |
| POST | `/trips/{tripId}/days` | 新增一天 |
| GET | `/trips/{tripId}/days/{dayId}` | 获取单日详情 |
| PATCH | `/trips/{tripId}/days/{dayId}` | 修改日期、标题和可用时间 |
| DELETE | `/trips/{tripId}/days/{dayId}` | 删除日程 |

```json
{
  "tripCityId": "trip_city_uuid",
  "dayNumber": 1,
  "date": "2026-08-12",
  "title": "初见山城",
  "availableFrom": "09:00",
  "availableUntil": "21:00"
}
```

建议唯一约束：`(trip_id, day_number)` 和 `(trip_id, date)`。

## 8. P0：地点接口

| Method | Path | 说明 |
| --- | --- | --- |
| GET | `/places/search` | 通过后端搜索 POI |
| POST | `/places` | 创建用户自定义地点 |
| GET | `/places/{placeId}` | 获取地点详情 |
| PATCH | `/places/{placeId}` | 修改用户自定义地点 |

```http
GET /api/v1/places/search?query=洪崖洞&city=重庆&lat=29.56&lng=106.57&limit=10
```

地图服务密钥必须保存在后端。后端对外部 POI 结果进行归一化，前端不依赖某一个地图供应商的原始字段。

建议统一返回：

```json
{
  "id": "place_uuid",
  "name": "洪崖洞",
  "category": "ATTRACTION",
  "address": "重庆市渝中区",
  "location": { "lat": 29.5626, "lng": 106.5784 },
  "provider": "AMAP",
  "providerPlaceId": "provider_id",
  "openingHours": null,
  "dataUpdatedAt": "2026-07-17T09:00:00+08:00"
}
```

## 9. P0：行程项目接口

| Method | Path | 说明 |
| --- | --- | --- |
| GET | `/trips/{tripId}/days/{dayId}/items` | 查询单日项目 |
| POST | `/trips/{tripId}/days/{dayId}/items` | 添加景点、餐厅、酒店或自由项 |
| PATCH | `/trips/{tripId}/days/{dayId}/items/{itemId}` | 修改时间、备注、预算、状态或锁定状态 |
| DELETE | `/trips/{tripId}/days/{dayId}/items/{itemId}` | 删除行程项目 |
| PUT | `/trips/{tripId}/days/{dayId}/items/order` | 批量调整日内顺序 |
| POST | `/trips/{tripId}/days/{dayId}/items/{itemId}/complete` | 标记已完成 |
| POST | `/trips/{tripId}/days/{dayId}/items/{itemId}/skip` | 标记已跳过 |

### 9.1 添加行程项

```json
{
  "type": "PLACE",
  "placeId": "place_uuid",
  "startTime": "09:30",
  "durationMinutes": 90,
  "priority": "MUST_VISIT",
  "estimatedCost": {
    "amount": 0,
    "currency": "CNY"
  },
  "note": "早上人少，适合拍照",
  "locked": false,
  "sortOrder": 1
}
```

### 9.2 批量排序

```http
PUT /api/v1/trips/{tripId}/days/{dayId}/items/order
```

```json
{
  "version": 5,
  "items": [
    { "itemId": "item_1", "sortOrder": 1 },
    { "itemId": "item_3", "sortOrder": 2 },
    { "itemId": "item_2", "sortOrder": 3 }
  ]
}
```

`version` 用于乐观锁。如果页面上的数据已过期，返回 `409 TRIP_VERSION_CONFLICT`。

## 10. P1：路线规划接口

| Method | Path | 说明 |
| --- | --- | --- |
| POST | `/trips/{tripId}/route-plans/generate` | 生成全旅行的每日分组与路线 |
| POST | `/trips/{tripId}/days/{dayId}/route-plans/generate` | 重新规划单日路线 |
| GET | `/trips/{tripId}/days/{dayId}/route-plans` | 查询路线版本 |
| GET | `/trips/{tripId}/days/{dayId}/route-plans/{routePlanId}` | 查询路线和通勤段 |
| POST | `/trips/{tripId}/days/{dayId}/route-plans/{routePlanId}/activate` | 将某个版本设为正式路线 |

### 10.1 生成单日路线

```json
{
  "travelModes": ["WALKING", "TRANSIT"],
  "optimizeFor": "BALANCED",
  "departureTime": "09:00",
  "returnToHotel": true,
  "preserveLockedItems": true
}
```

路线生成可能超过普通 HTTP 请求的舒适时间，建议返回 `202 Accepted`：

```json
{
  "data": {
    "jobId": "job_uuid",
    "status": "QUEUED",
    "pollUrl": "/api/v1/jobs/job_uuid"
  }
}
```

### 10.2 路线结果

```json
{
  "data": {
    "id": "route_plan_uuid",
    "dayId": "day_uuid",
    "version": 3,
    "status": "CANDIDATE",
    "summary": {
      "distanceMeters": 18600,
      "travelMinutes": 82,
      "walkingMinutes": 35,
      "estimatedTransportCost": 2800
    },
    "orderedItemIds": ["item_1", "item_2", "item_3"],
    "legs": [
      {
        "fromItemId": "item_1",
        "toItemId": "item_2",
        "mode": "WALKING",
        "durationMinutes": 8,
        "distanceMeters": 620,
        "polyline": "encoded_polyline",
        "dataUpdatedAt": "2026-07-17T09:00:00+08:00"
      }
    ],
    "warnings": []
  }
}
```

## 11. P1：任务状态接口

| Method | Path | 说明 |
| --- | --- | --- |
| GET | `/jobs/{jobId}` | 查询路线或 AI 任务状态 |
| DELETE | `/jobs/{jobId}` | 请求取消任务 |

状态：`QUEUED` / `RUNNING` / `SUCCEEDED` / `FAILED` / `CANCELLED`。

第一版可以轮询 `GET /jobs/{jobId}`；后续可增加 SSE：

```text
GET /api/v1/jobs/{jobId}/events
```

## 12. P2：AI 行程调整接口

AI 不直接修改 `TripDay` 或 `TripItem`。它只生成 `ChangeProposal`，之后由用户确认、拒绝或撤销。

```mermaid
flowchart LR
    A["用户自然语言"] --> B["AI 生成变更提案"]
    B --> C["前端展示变更摘要"]
    C -->|Confirm| D["原子应用变更"]
    C -->|Reject| E["保留原行程"]
    D --> F["生成撤销记录"]
```

| Method | Path | 说明 |
| --- | --- | --- |
| POST | `/trips/{tripId}/ai/proposals` | 提交新调整请求 |
| GET | `/trips/{tripId}/ai/proposals/{proposalId}` | 查询提案 |
| POST | `/trips/{tripId}/ai/proposals/{proposalId}/confirm` | 确认并原子应用变更 |
| POST | `/trips/{tripId}/ai/proposals/{proposalId}/reject` | 拒绝提案 |
| POST | `/trips/{tripId}/changes/{changeId}/undo` | 撤销最近一次已应用变更 |

### 12.1 生成提案

```json
{
  "message": "今天下雨，我有点累，少走路并提前回酒店",
  "dayId": "day_uuid",
  "context": {
    "currentTime": "2026-08-12T14:20:00+08:00",
    "currentLocation": null
  }
}
```

提案响应：

```json
{
  "data": {
    "id": "proposal_uuid",
    "status": "AWAITING_CONFIRMATION",
    "summary": "删除 1 个未锁定景点，将晚餐提前 60 分钟，改用出租车返回酒店",
    "operations": [
      {
        "type": "REMOVE_ITEM",
        "itemId": "item_uuid",
        "before": { "name": "南山一棵树" },
        "after": null
      }
    ],
    "warnings": ["出租车费用为估算值"],
    "expiresAt": "2026-08-12T15:20:00+08:00"
  }
}
```

### 12.2 确认提案

```json
{
  "expectedTripVersion": 8
}
```

如果提案生成后用户已手动修改行程，返回 `409 PROPOSAL_STALE`，要求重新生成。

## 13. 预算接口

| Method | Path | 说明 |
| --- | --- | --- |
| GET | `/trips/{tripId}/budget` | 查询预算概览 |
| PATCH | `/trips/{tripId}/budget` | 修改总预算和币种 |
| GET | `/trips/{tripId}/expenses` | 查询实际支出 |
| POST | `/trips/{tripId}/expenses` | 记录支出 |
| PATCH | `/trips/{tripId}/expenses/{expenseId}` | 修改支出 |
| DELETE | `/trips/{tripId}/expenses/{expenseId}` | 删除支出 |

前端详情页的预算卡片可以直接使用 `GET /trips/{tripId}/budget`。

## 14. 前端页面与 API 映射

| 前端页面 | 首要接口 |
| --- | --- |
| 首页 `/` | `GET /trips?limit=10`、`GET /trips/{tripId}/overview` |
| 创建页 `/trips/new` | `POST /trips` |
| 地图规划 `/planner/:id` | `GET /trips/{tripId}/planner`、TripItem CRUD、Place Search、RoutePlan Generate |
| 我的计划 `/plans` | `GET /trips?status=&query=`、`DELETE /trips/{tripId}` |
| 旅行详情 `/trips/:id` | `GET /trips/{tripId}/overview`、`GET /trips/{tripId}/days`、`GET /trips/{tripId}/budget` |
| AI 侧边栏 | Proposal Create / Get / Confirm / Reject / Undo |

### 14.1 规划页聚合响应

`GET /trips/{tripId}/planner` 是面向页面的聚合查询，用于避免初次进入规划页时发起过多串行请求。

```json
{
  "data": {
    "trip": {},
    "cities": [],
    "days": [
      {
        "id": "day_uuid",
        "items": [],
        "activeRoutePlan": null
      }
    ],
    "places": {},
    "permissions": {
      "canEdit": true,
      "canDelete": true
    },
    "version": 8
  }
}
```

## 15. 并发、事务和删除策略

### 15.1 乐观锁

- `Trip` 保存 `version`。
- 批量排序、确认 AI 提案和激活路线时传入预期版本。
- 版本不匹配返回 `409`，前端提示刷新数据。

### 15.2 事务

以下操作必须在单个数据库事务中完成：

- 创建 Trip + TripCity + TripDay。
- 批量更新 TripItem 顺序。
- 激活 RoutePlan 并应用新顺序。
- 确认 AI ChangeProposal。
- 撤销已应用变更。

### 15.3 删除

- `Trip` 使用软删除，便于误删恢复和撤销。
- `TripItem` 可使用软删除或变更日志，便于 AI 撤销。
- `Place` 是可复用主数据，删除 TripItem 时不删除 Place。
- 用户注销采用异步数据删除任务。

## 16. 权限与安全

1. 所有 `/trips/{tripId}` 接口必须校验 `trip.user_id == current_user.id`。
2. 不能只依赖前端传入的 `userId`。
3. 地图和 LLM API Key 不得返回前端。
4. 特殊要求、位置和用户记忆属于敏感个人数据，日志中不记录原文。
5. 位置信息只在用户明确授权后上传。
6. AI 确认接口必须检查提案归属、过期时间、Trip 版本和幂等键。

## 17. 实时数据标记

营业时间、票价、天气和通勤时间可能变化。相关响应应包含：

```json
{
  "source": "AMAP",
  "dataUpdatedAt": "2026-07-17T09:00:00+08:00",
  "isEstimate": true,
  "verificationRequired": true
}
```

AI 不得将无法验证的实时信息写成确定事实。

## 18. 实施顺序

### Phase 1：前端持久化

1. `GET /trips`
2. `POST /trips`
3. `GET /trips/{tripId}/planner`
4. TripDay 与 TripItem CRUD
5. `GET /trips/{tripId}/overview`
6. 前端用 API 替换 `src/data/mock.ts`

### Phase 2：地图与路线

1. Place Search
2. RoutePlan Generate
3. Job Status
4. RoutePlan Activate
5. 行程锁定和批量排序

### Phase 3：AI Agent

1. ChangeProposal Create
2. Proposal Confirm / Reject
3. Change Undo
4. SSE 流式状态
5. 用户偏好与旅行记忆

## 19. OpenAPI 与联调建议

- Spring Boot 使用 `springdoc-openapi` 生成 OpenAPI 3.1 文档。
- 前端根据 OpenAPI 自动生成 TypeScript Client 和类型，减少手写字段不一致。
- 在 CI 中检查 OpenAPI breaking changes。
- 开发环境使用 Mock Server，使前端可以在后端完成前按合同联调。
- API 返回字段使用 camelCase，数据库字段使用 snake_case。

## 20. MVP 最小接口集

如果希望尽快让当前 5 个页面从 Mock Data 转为真实数据，第一版只需先实现：

```text
GET    /api/v1/trips
POST   /api/v1/trips
GET    /api/v1/trips/{tripId}/overview
GET    /api/v1/trips/{tripId}/planner
PATCH  /api/v1/trips/{tripId}
DELETE /api/v1/trips/{tripId}

POST   /api/v1/trips/{tripId}/days/{dayId}/items
PATCH  /api/v1/trips/{tripId}/days/{dayId}/items/{itemId}
DELETE /api/v1/trips/{tripId}/days/{dayId}/items/{itemId}
PUT    /api/v1/trips/{tripId}/days/{dayId}/items/order
```

这 10 个接口可以先完成创建旅行、列表查询、详情展示、地点增删修改和顺序保存。地图搜索、路线规划和 AI 提案可以在此基础上逐步增加。
