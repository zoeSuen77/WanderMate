# WanderMate 后端

个人旅行助手的本地后端，服务于 Vue 3 前端。默认使用文件型 H2 数据库，同时支持 PostgreSQL；地图未配置时使用本地路线估算。

## 技术栈

- Java 17 或更高版本
- Spring Boot 4.1
- Spring Web MVC / Validation
- Spring Data JPA
- H2（默认）/ PostgreSQL（可选）

## 本地启动

```bash
./mvnw spring-boot:run
```

服务地址为 `http://localhost:8080`，健康检查为 `GET /actuator/health`。首次启动会写入重庆、上海、东京三份演示数据。数据库保存在 `backend/data/`。

运行测试：

```bash
./mvnw test
```

## PostgreSQL

设置连接环境变量后启用 `postgres` profile：

```bash
DB_URL=jdbc:postgresql://localhost:5432/wandermate \
DB_USERNAME=postgres \
DB_PASSWORD=postgres \
./mvnw spring-boot:run -Dspring-boot.run.profiles=postgres
```

## 高德地图

```bash
export AMAP_JS_KEY="你的 Web 端 Key"
export AMAP_SECURITY_CODE="你的安全密钥"
export AMAP_WEB_SERVICE_KEY="你的 Web 服务 Key"
./mvnw spring-boot:run
```

`AMAP_WEB_SERVICE_KEY` 只在后端使用，负责 POI 搜索与步行、驾车、骑行和公交路线请求。未设置时地图搜索接口不可用，行程路线生成自动使用本地估算，不影响其他业务功能。

## API

所有正常 JSON 响应均为 `{ "data": ... }`；错误响应包含 `code`、`message`、`fieldErrors` 和 `timestamp`。

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET / POST | `/api/v1/trips` | 查询 / 创建旅行计划 |
| GET / PATCH / DELETE | `/api/v1/trips/{tripId}` | 查看 / 更新 / 删除旅行计划 |
| GET | `/api/v1/trips/{tripId}/planner` | 地图规划页聚合数据 |
| GET | `/api/v1/trips/{tripId}/overview` | 旅行详情页聚合数据 |
| GET | `/api/v1/trips/{tripId}/days` | 每日行程 |
| POST | `/api/v1/trips/{tripId}/days/{dayId}/items` | 添加地点 |
| PATCH / DELETE | `/api/v1/trips/{tripId}/days/{dayId}/items/{itemId}` | 修改 / 删除地点 |
| PUT | `/api/v1/trips/{tripId}/days/{dayId}/items/order` | 调整地点顺序 |
| POST | `/api/v1/trips/{tripId}/days/{dayId}/route-plans/generate` | 生成并持久化当日路线 |
| GET | `/api/v1/map/config` | 获取前端地图开关与 JS API 配置 |
| GET | `/api/v1/map/places/search?city=...&keyword=...` | 搜索真实 POI |
| POST | `/api/v1/map/routes` | 计算两点间路线 |
| GET | `/api/v1/places/search?query=...` | 搜索用户地点 |
| GET | `/api/v1/users/me` | 当前本地用户 |

金额使用最小货币单位，例如 `500000 CNY` 表示人民币 5000 元。路线优先使用已配置的高德 Provider，未配置或外部调用失败时使用确定性的本地估算。
