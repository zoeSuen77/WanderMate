# WanderMate 数据库 ER 设计

## 1. 文档目标

本文档定义 WanderMate 旅行助手的核心业务数据模型，重点解决以下问题：

- 一个用户可以创建多个旅行计划。
- 一个旅行可以包含多个城市。
- 每一天行程都明确属于某个旅行和某个旅行城市。
- 每一天可以安排多个行程项目。
- 行程项目可以引用可复用的标准地点。
- 一天可以保存多个路线方案或历史版本。
- 一个路线方案由多个相邻行程项目之间的路线段组成。

当前是概念与逻辑模型，字段类型使用通用 SQL 表达。实际落地到 PostgreSQL、MySQL 或 SQLite/D1 时，可根据数据库方言调整 UUID、JSON、条件唯一索引和时间类型。

## 2. 核心关系

```text
User 1 ─── N Trip

Trip 1 ─── N TripCity
Trip 1 ─── N TripDay

TripCity 1 ─── N TripDay

TripDay 1 ─── N TripItem
Place   1 ─── N TripItem

TripDay   1 ─── N RoutePlan
RoutePlan 1 ─── N RouteLeg

TripItem 1 ─── N RouteLeg (from_item)
TripItem 1 ─── N RouteLeg (to_item)
```

更准确的可选性是：

- `TripItem.place_id` 可为空，因此一个 TripItem 引用 `0..1` 个 Place。
- TripDay 在尚未计算路线时可以没有 RoutePlan，因此是 `0..N`。
- RoutePlan 在尚未生成通勤段时可以没有 RouteLeg，因此是 `0..N`。

## 3. Mermaid ER 图

```mermaid
erDiagram
    USER ||--o{ TRIP : owns
    TRIP ||--o{ TRIP_CITY : contains
    TRIP ||--o{ TRIP_DAY : has
    TRIP_CITY ||--o{ TRIP_DAY : schedules
    TRIP_DAY ||--o{ TRIP_ITEM : contains
    PLACE o|--o{ TRIP_ITEM : referenced_by
    TRIP_DAY ||--o{ ROUTE_PLAN : has_versions
    ROUTE_PLAN ||--o{ ROUTE_LEG : contains
    TRIP_ITEM ||--o{ ROUTE_LEG : starts_from
    TRIP_ITEM ||--o{ ROUTE_LEG : ends_at

    USER {
        uuid id PK
        string email UK
        string display_name
        string avatar_url
        datetime created_at
        datetime updated_at
    }

    TRIP {
        uuid id PK
        uuid user_id FK
        string title
        date start_date
        date end_date
        decimal budget
        string currency
        string travel_pace
        int traveler_count
        text special_requirements
        string status
        datetime created_at
        datetime updated_at
    }

    TRIP_CITY {
        uuid id PK
        uuid trip_id FK
        string city_name
        string country_name
        string city_code
        decimal latitude
        decimal longitude
        date arrival_date
        date departure_date
        int sort_order
        datetime created_at
        datetime updated_at
    }

    TRIP_DAY {
        uuid id PK
        uuid trip_id FK
        uuid trip_city_id FK
        int day_index
        date trip_date
        string title
        text notes
        datetime created_at
        datetime updated_at
    }

    PLACE {
        uuid id PK
        string name
        string place_type
        string address
        string city_name
        string country_name
        decimal latitude
        decimal longitude
        string provider
        string provider_place_id
        decimal rating
        json opening_hours
        datetime created_at
        datetime updated_at
    }

    TRIP_ITEM {
        uuid id PK
        uuid trip_day_id FK
        uuid place_id FK
        string item_type
        string title
        time planned_start_time
        time planned_end_time
        int duration_minutes
        int sort_order
        text notes
        decimal estimated_cost
        string currency
        string status
        boolean is_locked
        string place_name_snapshot
        string address_snapshot
        decimal latitude_snapshot
        decimal longitude_snapshot
        datetime created_at
        datetime updated_at
    }

    ROUTE_PLAN {
        uuid id PK
        uuid trip_day_id FK
        int version
        string travel_mode
        int total_distance_meters
        int total_duration_minutes
        decimal estimated_cost
        string currency
        text overview_polyline
        string provider
        string status
        boolean is_active
        datetime calculated_at
        datetime created_at
        datetime updated_at
    }

    ROUTE_LEG {
        uuid id PK
        uuid route_plan_id FK
        uuid from_trip_item_id FK
        uuid to_trip_item_id FK
        int sort_order
        string travel_mode
        int distance_meters
        int duration_minutes
        decimal estimated_cost
        string currency
        text instructions
        text polyline
        datetime created_at
        datetime updated_at
    }
```

## 4. 实体设计

### 4.1 User（用户）

用户是旅行计划的所有者。当前个人版采用 `User 1 → N Trip`。

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| `id` | UUID/String | PK | 用户 ID |
| `email` | String | UNIQUE, NOT NULL | 登录邮箱 |
| `display_name` | String | NULL | 显示名称 |
| `avatar_url` | String | NULL | 用户头像 |
| `created_at` | DateTime | NOT NULL | 创建时间 |
| `updated_at` | DateTime | NOT NULL | 更新时间 |

如果未来支持多人协作，建议新增 `TripMember`，而不要将多个用户 ID 直接存在 Trip 中。

### 4.2 Trip（旅行计划）

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| `id` | UUID/String | PK | 旅行 ID |
| `user_id` | UUID/String | FK, NOT NULL | 关联 User |
| `title` | String | NOT NULL | 旅行标题 |
| `start_date` | Date | NOT NULL | 出发日期 |
| `end_date` | Date | NOT NULL | 结束日期 |
| `budget` | Decimal | NULL | 总预算 |
| `currency` | String | NOT NULL | 币种，如 `CNY` |
| `travel_pace` | String | NULL | 轻松、适中或紧凑 |
| `traveler_count` | Integer | NOT NULL | 同行人数 |
| `special_requirements` | Text | NULL | 特殊要求 |
| `status` | String | NOT NULL | `draft/planning/upcoming/ongoing/completed/archived` |
| `created_at` | DateTime | NOT NULL | 创建时间 |
| `updated_at` | DateTime | NOT NULL | 更新时间 |

建议约束：

```text
CHECK (end_date >= start_date)
CHECK (traveler_count > 0)
CHECK (budget IS NULL OR budget >= 0)
```

### 4.3 TripCity（旅行城市）

TripCity 表示一段旅行中的某个城市站点，支持“东京 → 京都 → 大阪”等多城市行程。

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| `id` | UUID/String | PK | 旅行城市 ID |
| `trip_id` | UUID/String | FK, NOT NULL | 关联 Trip |
| `city_name` | String | NOT NULL | 城市名称 |
| `country_name` | String | NULL | 国家或地区 |
| `city_code` | String | NULL | 内部或第三方城市编码 |
| `latitude` | Decimal | NULL | 城市中心纬度 |
| `longitude` | Decimal | NULL | 城市中心经度 |
| `arrival_date` | Date | NULL | 抵达日期 |
| `departure_date` | Date | NULL | 离开日期 |
| `sort_order` | Integer | NOT NULL | 城市顺序，从 1 开始 |
| `created_at` | DateTime | NOT NULL | 创建时间 |
| `updated_at` | DateTime | NOT NULL | 更新时间 |

建议约束与索引：

```text
UNIQUE (trip_id, sort_order)
UNIQUE (trip_id, id)             -- 用于 TripDay 的组合外键
INDEX  (trip_id)
CHECK  (sort_order > 0)
CHECK  (departure_date IS NULL OR arrival_date IS NULL OR departure_date >= arrival_date)
```

### 4.4 TripDay（每日行程）

TripDay 同时关联 Trip 和 TripCity。这是本次设计的重点：每一天不仅属于某段旅行，还必须明确它位于哪个城市。

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| `id` | UUID/String | PK | 每日行程 ID |
| `trip_id` | UUID/String | FK, NOT NULL | 关联 Trip |
| `trip_city_id` | UUID/String | FK, NOT NULL | 关联 TripCity |
| `day_index` | Integer | NOT NULL | Day 1、Day 2 的序号 |
| `trip_date` | Date | NOT NULL | 实际日期 |
| `title` | String | NULL | 当日主题，如“初见山城” |
| `notes` | Text | NULL | 当日备注 |
| `created_at` | DateTime | NOT NULL | 创建时间 |
| `updated_at` | DateTime | NOT NULL | 更新时间 |

建议约束与索引：

```text
UNIQUE (trip_id, day_index)
UNIQUE (trip_id, trip_date)
INDEX  (trip_city_id)
CHECK  (day_index > 0)
```

为避免出现“TripDay 属于旅行 A，却引用了旅行 B 的 TripCity”，不应只分别建立两个普通外键。推荐使用组合外键：

```text
FOREIGN KEY (trip_id, trip_city_id)
REFERENCES trip_cities (trip_id, id)
```

这个约束保证 TripDay 和 TripCity 一定属于同一个 Trip。

### 4.5 Place（标准地点）

Place 是可在多个旅行中复用的 POI，例如洪崖洞、某家酒店或餐厅。

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| `id` | UUID/String | PK | 地点 ID |
| `name` | String | NOT NULL | 地点名称 |
| `place_type` | String | NOT NULL | `attraction/restaurant/hotel/shop/transport/other` |
| `address` | String | NULL | 地址 |
| `city_name` | String | NULL | 所在城市 |
| `country_name` | String | NULL | 国家或地区 |
| `latitude` | Decimal | NOT NULL | 纬度 |
| `longitude` | Decimal | NOT NULL | 经度 |
| `provider` | String | NULL | 数据来源，如 `amap/google/manual` |
| `provider_place_id` | String | NULL | 第三方地点 ID |
| `rating` | Decimal | NULL | 评分 |
| `opening_hours` | JSON/Text | NULL | 营业时间 |
| `created_at` | DateTime | NOT NULL | 创建时间 |
| `updated_at` | DateTime | NOT NULL | 更新时间 |

建议唯一约束：

```text
UNIQUE (provider, provider_place_id)
```

对手动创建且没有第三方 ID 的 Place，不建议只通过名称强制去重。

### 4.6 TripItem（行程项目）

TripItem 表示时间线中的一个节点。`place_id` 应该允许为空，因为“自由活动”、“午休”、“办理入住”等项目不一定对应标准 Place。

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| `id` | UUID/String | PK | 行程项目 ID |
| `trip_day_id` | UUID/String | FK, NOT NULL | 关联 TripDay |
| `place_id` | UUID/String | FK, NULL | 可选关联 Place |
| `item_type` | String | NOT NULL | 景点、餐饮、酒店、交通、自定义等 |
| `title` | String | NOT NULL | 时间线显示名称 |
| `planned_start_time` | Time | NULL | 计划开始时间 |
| `planned_end_time` | Time | NULL | 计划结束时间 |
| `duration_minutes` | Integer | NULL | 计划停留时长 |
| `sort_order` | Integer | NOT NULL | 在当日行程中的顺序 |
| `notes` | Text | NULL | 用户备注 |
| `estimated_cost` | Decimal | NULL | 预算估算 |
| `currency` | String | NOT NULL | 币种 |
| `status` | String | NOT NULL | `planned/ongoing/completed/skipped/cancelled` |
| `is_locked` | Boolean | NOT NULL | 是否禁止 AI 或自动规划移动 |
| `*_snapshot` | String/Decimal | NULL | 行程创建时的地点快照 |
| `created_at` | DateTime | NOT NULL | 创建时间 |
| `updated_at` | DateTime | NOT NULL | 更新时间 |

建议约束：

```text
UNIQUE (trip_day_id, sort_order)
INDEX  (trip_day_id)
INDEX  (place_id)
CHECK  (sort_order > 0)
CHECK  (duration_minutes IS NULL OR duration_minutes >= 0)
CHECK  (estimated_cost IS NULL OR estimated_cost >= 0)
```

保留地点快照是为了避免第三方 Place 名称、地址或坐标改变后，影响已创建的历史行程。

### 4.7 RoutePlan（每日路线方案）

RoutePlan 代表某一天的完整路线方案。TripDay 与 RoutePlan 不再设计为严格 `1:1`，而是 `1:N`，因为同一天可能存在：

- 步行、公共交通、驾车等不同方案。
- AI 调整前后的不同版本。
- 当前有效方案和已归档历史方案。

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| `id` | UUID/String | PK | 路线方案 ID |
| `trip_day_id` | UUID/String | FK, NOT NULL | 关联 TripDay |
| `version` | Integer | NOT NULL | 当日路线版本号 |
| `travel_mode` | String | NOT NULL | `mixed/walking/transit/driving/cycling` |
| `total_distance_meters` | Integer | NULL | 总距离 |
| `total_duration_minutes` | Integer | NULL | 总通勤时长 |
| `estimated_cost` | Decimal | NULL | 总交通费用估算 |
| `currency` | String | NOT NULL | 币种 |
| `overview_polyline` | Text | NULL | 整体路线折线 |
| `provider` | String | NULL | 路线数据提供方 |
| `status` | String | NOT NULL | `draft/ready/failed/archived` |
| `is_active` | Boolean | NOT NULL | 是否为当日当前生效方案 |
| `calculated_at` | DateTime | NULL | 路线计算时间 |
| `created_at` | DateTime | NOT NULL | 创建时间 |
| `updated_at` | DateTime | NOT NULL | 更新时间 |

建议约束与索引：

```text
UNIQUE (trip_day_id, version)
INDEX  (trip_day_id, is_active)
CHECK  (version > 0)
CHECK  (total_distance_meters IS NULL OR total_distance_meters >= 0)
CHECK  (total_duration_minutes IS NULL OR total_duration_minutes >= 0)
```

业务上必须保证每个 TripDay 最多只有一个 `is_active = true` 的 RoutePlan。

- PostgreSQL 可使用条件唯一索引。
- 不支持条件索引的数据库可在事务中先将旧方案设为 `false`，再激活新方案。

### 4.8 RouteLeg（路线段）

RouteLeg 代表两个相邻 TripItem 之间的一段通勤，例如：

```text
解放碑 ──步行 8 分钟──> 八一好吃街
八一好吃街 ──地铁 18 分钟──> 洪崖洞
```

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| `id` | UUID/String | PK | 路线段 ID |
| `route_plan_id` | UUID/String | FK, NOT NULL | 关联 RoutePlan |
| `from_trip_item_id` | UUID/String | FK, NOT NULL | 起点 TripItem |
| `to_trip_item_id` | UUID/String | FK, NOT NULL | 终点 TripItem |
| `sort_order` | Integer | NOT NULL | 在 RoutePlan 中的顺序 |
| `travel_mode` | String | NOT NULL | 该段实际通勤方式 |
| `distance_meters` | Integer | NULL | 该段距离 |
| `duration_minutes` | Integer | NULL | 该段预计时长 |
| `estimated_cost` | Decimal | NULL | 该段费用估算 |
| `currency` | String | NOT NULL | 币种 |
| `instructions` | Text/JSON | NULL | 换乘、步行或导航说明 |
| `polyline` | Text | NULL | 该段地图折线 |
| `created_at` | DateTime | NOT NULL | 创建时间 |
| `updated_at` | DateTime | NOT NULL | 更新时间 |

建议约束与索引：

```text
UNIQUE (route_plan_id, sort_order)
UNIQUE (route_plan_id, from_trip_item_id, to_trip_item_id)
INDEX  (from_trip_item_id)
INDEX  (to_trip_item_id)
CHECK  (sort_order > 0)
CHECK  (from_trip_item_id <> to_trip_item_id)
CHECK  (distance_meters IS NULL OR distance_meters >= 0)
CHECK  (duration_minutes IS NULL OR duration_minutes >= 0)
```

业务层或数据库触发器还应验证：

- `from_trip_item_id` 和 `to_trip_item_id` 属于同一个 TripDay。
- 这个 TripDay 与 RoutePlan 的 `trip_day_id` 一致。
- RouteLeg 按 `sort_order` 连续。
- 上一段的 `to_trip_item_id` 与下一段的 `from_trip_item_id` 一致。

## 5. TripCity → TripDay 设计说明

### 5.1 为什么不能只保留 Trip → TripDay

如果 TripDay 只关联 Trip，多城市旅行中将无法直接回答：

- Day 3 属于哪个城市？
- 地图默认应定位到哪个城市？
- 某个景点是否被安排到错误城市的日程？
- 跨城日如何查询与调整？

因此 TripDay 必须关联 TripCity。

### 5.2 为什么 TripDay 还要保留 trip_id

理论上可以通过 `trip_city_id → TripCity.trip_id` 间接得到 Trip，但保留 `trip_id` 有以下好处：

- 查询某段旅行的全部日程时不必连接 TripCity。
- 可直接建立 `(trip_id, day_index)` 唯一约束。
- 更清晰地表达 Trip 与 TripDay 的业务关系。

但保留冗余外键必须同时使用组合外键，避免 `trip_id` 与 `trip_city_id` 指向不同旅行。

### 5.3 跨城市日程

建议将一天指定给“当晚住宿城市”或“当日主要游玩城市”。跨城交通作为 TripItem 放在当日时间线中。

例如：

```text
Day 3 / TripCity = 京都
08:00 东京酒店退房
09:00 东京站 → 京都站
12:00 京都酒店寄存行李
14:00 清水寺
```

如果未来需要对单日内的多城市停留进行精确统计，可再为 TripItem 增加可选 `trip_city_id`，但 MVP 阶段没有必要提前复杂化。

## 6. RoutePlan + RouteLeg 设计说明

### 6.1 两层路线模型

```text
TripDay
  └─ RoutePlan（一天的完整方案）
       ├─ RouteLeg 1（TripItem 1 → TripItem 2）
       ├─ RouteLeg 2（TripItem 2 → TripItem 3）
       └─ RouteLeg 3（TripItem 3 → TripItem 4）
```

RoutePlan 负责方案级数据：

- 版本号和是否生效。
- 总距离、总时长、总费用。
- 默认通勤方式。
- 整体地图折线。
- 计算来源与时间。

RouteLeg 负责两个行程节点之间的细节：

- 起点和终点 TripItem。
- 步行、地铁、公交、驾车等实际方式。
- 单段距离、时长和费用。
- 换乘说明和单段折线。

### 6.2 为什么不只在 TripItem 上保存交通建议

如果将“步行 8 分钟”直接存在某个 TripItem 上，无法明确它是：

- 从上一站到当前站，还是从当前站到下一站。
- 哪一个 RoutePlan 版本的结果。
- 纯文本建议，还是可在地图上显示的真实路线。

RouteLeg 将交通信息建模为“两个 TripItem 之间的边”，与前端中显示在两个时间线节点之间的通勤卡片一致。

### 6.3 版本替换流程

当用户或 AI 调整了当日 TripItem 的顺序时，建议使用事务：

```text
1. 读取当前 active RoutePlan
2. 创建 version + 1 的新 RoutePlan，is_active = false
3. 计算并批量写入新 RouteLeg
4. 校验新 RoutePlan 的完整性
5. 将旧 RoutePlan.is_active 设为 false
6. 将新 RoutePlan.is_active 设为 true
7. 提交事务
```

如果计算失败，保留旧的 active RoutePlan，新方案标记为 `failed`。

## 7. 删除策略

| 被删除实体 | 推荐行为 |
| --- | --- |
| User | 个人数据注销时级联删除 Trip，或先进入软删除保留期 |
| Trip | CASCADE 删除 TripCity、TripDay，再级联 TripItem、RoutePlan、RouteLeg |
| TripCity | 如果存在 TripDay 则 RESTRICT，需要先迁移或删除日程 |
| TripDay | CASCADE 删除 TripItem、RoutePlan 和 RouteLeg |
| TripItem | 如果存在 RouteLeg，修改日程时应给旧 RoutePlan 归档并重算路线 |
| Place | 建议软删除；TripItem 保留快照，`place_id` 可设为 NULL |
| RoutePlan | CASCADE 删除 RouteLeg；通常优先归档而不是立即物理删除 |

## 8. 推荐索引汇总

```text
users(email)

trips(user_id, status)
trips(user_id, start_date)

trip_cities(trip_id, sort_order) UNIQUE

trip_days(trip_id, day_index) UNIQUE
trip_days(trip_id, trip_date) UNIQUE
trip_days(trip_city_id)

places(provider, provider_place_id) UNIQUE
places(city_name, place_type)

trip_items(trip_day_id, sort_order) UNIQUE
trip_items(place_id)

route_plans(trip_day_id, version) UNIQUE
route_plans(trip_day_id, is_active)

route_legs(route_plan_id, sort_order) UNIQUE
route_legs(from_trip_item_id)
route_legs(to_trip_item_id)
```

## 9. MVP 与后续扩展

### MVP 建议实现

- User
- Trip
- TripCity
- TripDay
- Place
- TripItem
- RoutePlan
- RouteLeg

### 后续可扩展表

- `TripMember`：多人协作与角色权限。
- `TripPreference`：预算、兴趣、交通和旅行节奏偏好。
- `TripChangeSet`：AI 调整建议、用户确认和撤销记录。
- `PlaceNote`：用户对地点的私人备注和收藏。
- `Booking`：酒店、门票、餐厅和交通预订。
- `Expense`：实际支出与预算对比。

## 10. 最终结论

本版 ER 设计将原有核心链路整理为：

```text
User
  └─ Trip
       ├─ TripCity
       │    └─ TripDay
       │         ├─ TripItem ──> Place
       │         └─ RoutePlan
       │              └─ RouteLeg
       └─ TripDay（直接关系，用于旅行级查询）
```

关键改动是：

1. TripDay 增加 `trip_city_id`，建立 `TripCity 1 → N TripDay`。
2. 使用 `(trip_id, trip_city_id)` 组合外键，避免日程与城市跨 Trip 错绑。
3. 将每日路线拆成 RoutePlan 和 RouteLeg。
4. TripDay 与 RoutePlan 设计为 `1:N`，支持多交通方案和版本历史。
5. RouteLeg 用 `from_trip_item_id` 和 `to_trip_item_id` 表示两个行程节点之间的交通段。

这个结构可以直接支撑当前前端中的多城市行程、每日时间线、地点详情、地图路线和点击通勤建议等功能。
