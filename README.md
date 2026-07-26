# WanderMate AI 旅行助手

WanderMate 是一个个人使用的旅行助手 Web App。当前版本包含 Vue 3 前端、Spring Boot 后端、本地 H2 数据库、完整的旅行/地点/路线规划 CRUD，以及可配置的高德地图、POI 搜索和真实路线规划；AI Agent 尚未接入。

## 当前状态

- 前端是 `src/` 下的 Vue 3 SPA，后端位于 `backend/`。
- 本地地址：[http://localhost:3000/](http://localhost:3000/)
- 技术栈：Vue 3 + TypeScript + Vite + Element Plus；Java 17 + Spring Boot + JPA + H2。
- `src/api/trips.ts` 封装 HTTP 请求，`src/stores/tripStore.ts` 负责 API 数据映射和共享状态。
- 创建、编辑、删除、地点变更与路线生成均写入后端数据库；localStorage 仅作为后端不可用时的只读缓存。
- 仓库中保留的 `app/`、`db/`、`worker/` 等旧模板文件不参与当前 Vue 应用的启动和构建。

## 快速开始

环境要求：Node.js `>=20`、Java 17 或更高版本。

`终端 1：启动后端：`

```bash
npm run dev:backend
```

`终端 2：启动前端：`

```bash
npm install
npm run dev
```

启动后访问：

```text
http://localhost:3000/
```

### 启用真实地图

没有地图 Key 时应用会自动使用静态原型地图，旅行和地点 CRUD 仍可正常使用。启用高德地图需要分别创建 Web 端（JS API）和 Web 服务应用，然后在启动后端前设置：

```bash
export AMAP_JS_KEY="你的 Web 端 Key"
export AMAP_SECURITY_CODE="你的安全密钥"
export AMAP_WEB_SERVICE_KEY="你的 Web 服务 Key"
npm run dev:backend
```

变量模板见 `.env.example`。前端不直接保存 Web 服务 Key：POI 搜索和路线计算由 Spring Boot 调用高德 Web 服务；浏览器只获取 JS API 显示所需配置。请在高德控制台为 Web 端 Key 配置允许的域名（本地开发为 localhost），不要把真实 Key 提交到仓库。

其他命令：

```bash
npm run build    # TypeScript 检查并生成 dist/
npm run preview  # 本地预览生产构建
npm test         # 验证前端结构和 5 条路由
npm run test:backend # 后端上下文与业务集成测试
```

## 页面与路由

| 页面 | 路由 | 主要职责 |
| --- | --- | --- |
| 首页 | `/` | 展示行程目录、选择行程、预览地图、进入创建页或规划页 |
| 创建旅行计划 | `/trips/new` | 填写城市、日期、天数、预算、兴趣、节奏和特殊要求 |
| 地图式行程规划 | `/planner/:id?` | 三栏布局，查看每日行程、点位和地点详情，演示新增和删除地点 |
| 我的旅行计划 | `/plans` | 卡片列表、状态筛选、城市搜索、查看、编辑和删除 |
| 旅行详情 | `/trips/:id` | 展示旅行概要、Day 1–3 折叠时间线、小地图和预算概览 |

未匹配的地址会重定向到 `/`。除首页外，各主要页面都提供明确的返回首页入口。

## 运行时架构

```text
index.html
  └─ src/main.ts
       ├─ 创建 Vue App
       ├─ 注册 Vue Router
       ├─ 注册 Element Plus
       └─ 加载全局样式
            └─ App.vue
                 └─ AppShell.vue
                      ├─ 公共侧边导航
                      ├─ 创建旅行和用户入口
                      └─ <router-view>
                           ├─ HomeView
                           ├─ CreateTripView
                           ├─ PlannerView
                           ├─ PlansView
                           └─ TripDetailView
```

`PlannerView` 是特殊的全屏工作区。进入地图规划页时，`AppShell` 会隐藏公共侧边栏，改用规划页自己的顶部导航。

## 前端分层

### 1. 应用入口层

- `index.html`：Vite HTML 入口。
- `src/main.ts`：创建 Vue 应用，注册插件和全局样式。
- `src/App.vue`：根组件，挂载公共应用外壳。

### 2. 路由层

- `src/router/index.ts`：集中管理 5 个页面路由、页面标题和兜底重定向。
- 使用 `createWebHistory()`，URL 为正常路径，不使用 `#` 路由。

### 3. 页面层

- `src/views/HomeView.vue`：首页和行程选择。
- `src/views/CreateTripView.vue`：创建旅行表单。
- `src/views/PlannerView.vue`：地图式规划工作区。
- `src/views/PlansView.vue`：已保存计划集合。
- `src/views/TripDetailView.vue`：旅行日程与预算详情。

页面组件负责组合数据、处理页面级交互和执行路由跳转。

### 4. 公共组件层

- `src/components/AppShell.vue`：公共导航、品牌区、用户入口和路由容器。
- `src/components/MapCanvas.vue`：地图适配层；根据后端配置选择真实地图或静态兜底。
- `src/components/RealMap.vue`：高德 JS API 2.0 地图、真实经纬度点位和路线折线。
- `src/components/TripCard.vue`：旅行计划卡片，通过 `view` / `edit` / `remove` 事件通知父页面。
- `src/components/DayTimeline.vue`：展示单日的时间、地点、交通建议和预算。

### 5. API 与数据层

- `src/api/trips.ts`：统一封装旅行 `/api/v1` 请求、响应和错误处理。
- `src/api/maps.ts`：地图配置和 POI 搜索客户端。
- `src/stores/tripStore.ts`：跨页面共享状态、前后端字段映射与异步增删改操作。
- `backend/`：Spring Boot REST API、JPA 实体、Repository、Service、Controller 与初始化数据。
- H2 文件数据库默认写入 `backend/data/`；`postgres` profile 可切换 PostgreSQL。
- `src/data/mock.ts` 继续提供前端类型和后端未启动时的缓存兜底。

### 6. 样式层

- `src/styles/global.css`：包含颜色变量、公共布局、页面样式、静态地图绘制和响应式规则。
- Element Plus 提供表单、按钮、标签、折叠面板等基础交互组件，并通过自动导入按需打包。
- 五个业务页面使用路由懒加载；第三方依赖按 Vue 核心和排序能力拆分。
- 规划页排序支持鼠标与触屏拖动手柄、`Alt + ↑/↓` 键盘操作及上下移动按钮，并向读屏软件播报结果。

## 当前数据流

```text
Vue Views / Components
  ↓
src/stores/tripStore.ts（共享状态与字段映射）
  ├─ HomeView 读取行程和地图点位
  ├─ PlansView 筛选与删除
  ├─ PlannerView 编辑旅行和地点
  ├─ CreateTripView 创建旅行
  └─ TripDetailView 读取实时行程详情
  ↓
src/api/trips.ts
  ↓
Vite /api 代理 → Spring Boot :8080 → JPA → H2 / PostgreSQL
```

页面局部交互使用 Vue `ref` / `reactive` / `computed`，跨页面数据由轻量单例 Store 共享。应用启动时从后端加载聚合数据，写操作成功后再更新前端状态。

## 地图架构

```text
MapCanvas（前端适配层）
  ├─ 已配置 AMAP_JS_KEY → RealMap → 高德 JS API 2.0
  └─ 未配置 / 加载失败 → CSS/SVG 静态地图

PlannerView → /api/v1/map/places/search → MapService → AmapMapProvider
路线生成 → TripService → MapService → 高德路线 API
                                  └─ 调用失败或无 Key → 本地确定性估算
```

- POI 搜索结果包含高德地点 ID、地址和经纬度，添加到行程后持久化到数据库。
- “优化路线”按当日地点生成并保存 RoutePlan；有 Web 服务 Key 时保存真实距离、耗时和折线，无 Key 时使用离线确定性估算。
- 地点增删、跨天移动、拖拽排序或关键字段变更后，旧路线会标记为 `STALE`，前端不再将其作为有效路线绘制。
- 路线版本、地点顺序、计算来源和风险提示会持久化；当前版本支持查询历史，尚未提供历史版本重新激活入口。
- 规划页重新打开时从 `activeRoutePlan` 恢复折线，不依赖浏览器临时状态。
- `MapProvider` 接口隔离了高德实现，后续替换其他地图供应商时无需改旅行领域模型。

## 项目目录

```text
.
├─ index.html                  # 当前 Vue/Vite HTML 入口
├─ package.json               # 当前依赖和脚本
├─ vite.config.ts             # Vue 插件和 localhost:3000
├─ tsconfig*.json             # TypeScript 配置
├─ src/                       # 当前有效的 Vue 前端
│  ├─ main.ts
│  ├─ api/                    # Spring Boot API 客户端
│  ├─ App.vue
│  ├─ router/
│  ├─ views/
│  ├─ components/
│  ├─ data/
│  ├─ stores/
│  └─ styles/
├─ backend/                   # Spring Boot 后端与本地数据库配置
├─ public/                    # 公共静态资源
├─ tests/
│  ├─ prototype.test.mjs  # 当前 npm test 执行的测试
│  └─ rendered-html.test.mjs # 旧模板测试，当前不执行
├─ dist/                      # 构建产物，不提交
├─ prd.md                     # 产品需求文档
├─ MVP.md                     # MVP 范围
├─ mvp1地图式旅行规划功能需求.md
├─ Agent架构设计.md           # Agent 设计，尚未实现
├─ 数据库ER设计.md            # 当前后端实体关系的设计参考
├─ app/                       # 旧 React/vinext 模板，当前未运行
├─ db/                        # 旧/预留数据库骨架，当前未运行
├─ worker/                    # 旧 Cloudflare Worker 入口，当前未运行
├─ build/                     # 旧 Sites 构建插件，当前未运行
└─ .openai/hosting.json       # 保留的 Sites hosting 声明
```

## 当前边界

已实现：

- 5 个可导航并共享数据的前端页面。
- 旅行创建、编辑、删除和数据库持久化。
- 自定义地点表单、按天安排、锁定和后端路线生成。
- H2 本地数据库及 PostgreSQL profile。
- REST API、参数校验、统一错误响应和集成测试。
- Element Plus 表单和交互控件。
- 高德真实地图、POI 搜索、经纬度点位和路线规划，并提供静态地图/离线路线兜底。
- 行程卡片、时间线、筛选、搜索和局部增删交互。
- 桌面端与移动端响应式布局。

尚未实现：

- 用户注册、登录和真实用户头像。
- AI 行程生成、Agent 工具调用、人工确认和记忆。
- 真实分享、协作、予算结算和订单能力。

## 当前全栈架构

```text
Vue Views / Components
        │
        ▼
轻量 Trip Store
        │
        ▼
API Services
        │
        ▼
Backend API
  ├─ H2 / PostgreSQL
  ├─ Map / POI / Route Provider
  └─ Travel Agent
```

## 相关文档

- `prd.md`：完整产品需求。
- `MVP.md`：MVP 范围和阶段性目标。
- `mvp1地图式旅行规划功能需求.md`：地图式规划的细化需求。
- `Agent架构设计.md`：未来 Agent 架构参考，当前代码尚未实现。
- `数据库ER设计.md`：未来数据库模型参考，当前未接入。

## 注意事项

- 当前请以 `package.json`、`vite.config.ts` 和 `src/` 为有效实现。
- `app/`、`next.config.ts`、`db/`、`worker/` 和 `build/` 属于保留的旧模板/未来骨架，不代表当前运行架构。
- 本项目当前只需 localhost，未配置正式线上部署。
