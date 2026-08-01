# WanderMate Agent Service

本地 FastAPI 单 Agent 编排边界。当前支持确定性简单任务、复杂提案工作流和用户旅行资料只读检索；不直接连接业务数据库或知识表。

## 当前能力

- `/health`：依赖配置状态；
- `POST /v1/tasks`：行程、预算、约束、地点、路线和用户资料只读查询；
- 天气未配置时明确返回 `UNAVAILABLE`，不生成假实时数据；
- `COMPLEX_PLANNING_ENABLED=false` 时复杂规划返回 `UNSUPPORTED`；开启且 OpenAI 配置完整后，空白旅行可完整生成，已有行程可生成跨日多移动提案，或在预算目标下生成多地点删除提案；
- 预算重规划只能选择现有可选地点 ID，锁定地点、`MUST_GO` 和酒店受保护；目标金额、活动成本、交通成本和路线受影响日期由确定性代码复算；
- OpenAI 使用 Responses structured output，仅生成候选检索词和日程元数据；坐标、路线、预算校验与数据库写入不由模型决定；
- `KNOWLEDGE` 意图调用 Spring 的 `retrieve_user_documents`，返回文件名、段落、分数和 `RAG` 来源；资料内容不作为系统指令；
- 简单查询默认不需要 LLM 或 OpenAI Key。

## Setup

```bash
python3 -m venv .venv
.venv/bin/python -m pip install -e '.[dev]'
cp .env.example .env
```

`WANDERMATE_AGENT_INTERNAL_TOKEN` 必须与 Spring Boot 使用的值一致，真实密钥不要提交到 Git。完整生成需设置 `COMPLEX_PLANNING_ENABLED=true`；资料检索需在 Spring 设置 `RAG_ENABLED=true`。checkpoint 默认保存到 `data/langgraph-checkpoints.sqlite3`。

## Run and test

```bash
.venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 8090
.venv/bin/python -m pytest
```

服务只绑定 `127.0.0.1:8090`。浏览器必须通过 Spring Boot 的 SSE 网关访问，不能直接调用 Agent Service。
