你的 Agent 架构可以设计成 **“主图负责调度决策，子图负责检索执行”**。这样比普通 RAG 高级，因为它不是单次检索，而是一个可控的多步骤工作流。

一句话：

> **主 Agent 像项目经理，负责理解问题、判断是否澄清、拆任务、分发子任务、聚合答案；子 Agent 像专家，负责针对一个子问题完成检索、重排、回答和置信度判断。**

---

# 1. 总体 Agent 架构

整体结构：

```text
用户问题
  ↓
Main Graph 主图
  ↓
[记忆检查 / 上下文压缩]
  ↓
[查询重写]
  ↓
[歧义检测]
  ↓
是否需要澄清？
  ├── 是 → Human-in-the-loop → 用户补充 → 回到查询重写
  └── 否
        ↓
[任务拆解]
        ↓
Send API 并行分发
        ↓
Sub Retrieval Graph 子图 1
Sub Retrieval Graph 子图 2
Sub Retrieval Graph 子图 3
        ↓
[答案聚合]
        ↓
[最终回答]
        ↓
[记忆更新]
```

更像工程图：

```text
┌───────────────────────────────────────┐
│             Main Agent Graph           │
│                                       │
│  Query Rewrite                        │
│        ↓                              │
│  Ambiguity Detection                  │
│        ↓                              │
│  Human-in-the-loop if needed           │
│        ↓                              │
│  Task Decomposition                   │
│        ↓                              │
│  Send API Parallel Dispatch            │
│        ↓                              │
│  Answer Aggregation                   │
│        ↓                              │
│  Memory Update                        │
└───────────────────────────────────────┘
                 │
                 │ Send
                 ↓
┌───────────────────────────────────────┐
│         Sub Retrieval Agent Graph      │
│                                       │
│  Sub Query Rewrite                    │
│        ↓                              │
│  Hybrid Retrieval                     │
│        ↓                              │
│  Cross-Encoder Rerank                 │
│        ↓                              │
│  Sub Answer Generation                │
│        ↓                              │
│  Confidence Check                     │
└───────────────────────────────────────┘
```

---

# 2. 为什么要主图 + 子图？

不要把所有东西写成一个大 Agent。那样会很乱，而且不好测试。

你要这样理解：

## 主图 Main Graph

主图负责：

```text
这个问题要不要澄清？
这个问题怎么拆？
应该派几个子 Agent？
多个子 Agent 的结果怎么合并？
最后答案怎么组织？
```

它不直接做大量检索细节。

---

## 子图 Sub Graph

子图负责：

```text
针对一个具体子问题：
怎么改写成适合检索的问题？
怎么查文档？
怎么重排？
怎么生成局部答案？
这个局部答案可靠吗？
```

---

举例：

用户问：

> “父子分层索引、混合检索和 Cross-Encoder 重排分别解决什么问题？它们怎么一起提升 RAG 效果？”

主图拆成：

```text
Task 1：父子分层索引解决什么问题？
Task 2：混合检索解决什么问题？
Task 3：Cross-Encoder 重排解决什么问题？
Task 4：三者如何协同提升 RAG 效果？
```

然后 Send API 并行分发给 4 个子图。

每个子图查自己的资料，最后主图聚合。

---

# 3. Main Graph 具体节点设计

你的主图可以有这些节点：

```text
memory_check_node
query_rewrite_node
ambiguity_detection_node
clarification_node
task_decomposition_node
dispatch_subtasks_node
answer_aggregation_node
fallback_node
memory_update_node
```

---

## 3.1 memory_check_node

作用：

> 检查聊天历史是否太长，是否需要压缩。

输入：

```python
chat_history
compression_summary
original_query
```

输出：

```python
updated_chat_history
compression_summary
memory_debug
```

逻辑：

```text
如果历史对话不长：
    直接继续

如果历史对话太长：
    调用 LLM 生成结构化摘要
    保留最近几轮原文
    其余压缩进 summary
```

压缩摘要应该包含：

```text
用户目标
当前任务
已确认事实
重要约束
待澄清问题
```

---

## 3.2 query_rewrite_node

作用：

> 把用户问题改写成更适合检索的问题。

用户可能问：

```text
这个怎么部署？
```

如果上下文里之前聊的是 Qdrant，那么改写成：

```text
如何在本机或服务器上部署 Qdrant 向量数据库服务？
```

输出结构：

```json
{
  "rewritten_query": "如何在本机或服务器上部署 Qdrant 向量数据库服务？",
  "reason": "用户上一轮讨论的是 Qdrant 部署，因此补全省略对象。",
  "missing_info": []
}
```

注意：

这个节点不能乱补，只能基于：

```text
当前问题
聊天历史
压缩摘要
```

---

## 3.3 ambiguity_detection_node

作用：

> 判断问题是否模糊。

例如用户问：

```text
这个怎么弄？
```

系统应该判断：

```json
{
  "is_ambiguous": true,
  "ambiguity_type": "missing_entity",
  "clarification_question": "你指的是哪个模块？文档上传、索引构建、Agent架构，还是部署？",
  "confidence": 0.91
}
```

如果问题清晰：

```json
{
  "is_ambiguous": false,
  "ambiguity_type": "none",
  "clarification_question": "",
  "confidence": 0.88
}
```

---

## 3.4 clarification_node

作用：

> Human-in-the-loop。

如果问题模糊，不让 Agent 乱答，而是中断问用户。

流程：

```text
ambiguity_detection 判断问题不清晰
  ↓
clarification_node 触发 interrupt
  ↓
用户补充
  ↓
回到 query_rewrite_node
```

例子：

```text
用户：这个怎么部署？
AI：你指的是部署 Qdrant、Ollama、Gradio，还是整个 Agentic RAG 系统？
用户：整个系统本机部署
AI：继续执行
```

这个是你项目的加分点。

---

## 3.5 task_decomposition_node

作用：

> 把复杂问题拆成多个子任务。

输入：

```text
rewritten_query
```

输出：

```json
[
  {
    "sub_task_id": "task_1",
    "sub_query": "Agentic RAG 的主图应该包含哪些节点？",
    "purpose": "architecture",
    "priority": 1,
    "dependencies": []
  },
  {
    "sub_task_id": "task_2",
    "sub_query": "Agentic RAG 的子图如何完成检索生命周期？",
    "purpose": "retrieval",
    "priority": 2,
    "dependencies": []
  },
  {
    "sub_task_id": "task_3",
    "sub_query": "主图和子图之间如何通过 Send API 并行分发任务？",
    "purpose": "implementation",
    "priority": 3,
    "dependencies": []
  }
]
```

规则：

```text
简单问题：1 个任务
中等问题：2-3 个任务
复杂比较/分析问题：3-5 个任务
最多不要超过 5 个
```

---

## 3.6 dispatch_subtasks_node

作用：

> 用 LangGraph Send API 把多个子任务发给子图并行执行。

逻辑：

```python
def dispatch_subtasks(state):
    return [
        Send(
            "sub_retrieval_graph",
            {
                "sub_task_id": task["sub_task_id"],
                "sub_query": task["sub_query"],
                "chat_history": state["chat_history"],
                "compression_summary": state["compression_summary"]
            }
        )
        for task in state["decomposed_tasks"]
    ]
```

它的意义是：

```text
一个复杂问题
  ↓
拆成多个子问题
  ↓
多个子图并行检索
  ↓
速度更快，覆盖更全
```

---

## 3.7 answer_aggregation_node

作用：

> 把多个子图答案合并成最终答案。

它不能简单拼接，要做：

```text
去重
合并
冲突检测
引用整理
不足说明
```

输入：

```python
sub_answers
retrieved_contexts
original_query
rewritten_query
```

输出：

```python
final_answer
aggregation_debug
```

最终答案格式建议：

```text
直接回答

1. xxx
2. xxx
3. xxx

依据来源：
- 文档 A，第 x 节
- 文档 B，第 y 页

如果信息不足：
当前知识库没有找到 xxx 的明确说明。
```

---

## 3.8 fallback_node

作用：

> 防止系统崩溃或胡说。

触发情况：

```text
澄清超过 2 次
检索为空
LLM 输出 JSON 解析失败
子图失败
上下文不足
```

回答不能假装知道，要说：

```text
当前知识库中没有找到足够信息。你可以：
1. 上传相关文档；
2. 指定文档名；
3. 换一个更具体的问题。
```

---

# 4. Sub Retrieval Graph 子图设计

子图是每个子问题的完整 RAG 生命周期。

```text
sub_query
  ↓
rewrite_sub_query_node
  ↓
hybrid_retrieve_node
  ↓
rerank_node
  ↓
generate_sub_answer_node
  ↓
confidence_check_node
  ↓
return sub_answer
```

---

## 4.1 rewrite_sub_query_node

作用：

> 把子问题改写成适合检索的形式。

例如：

```text
原子问题：
“它怎么提升效果？”

改写：
“Cross-Encoder reranking 如何提升 RAG 检索上下文相关性？”
```

---

## 4.2 hybrid_retrieve_node

作用：

> 执行 Dense + Sparse 混合检索。

流程：

```text
sub_query
  ↓
Dense Retrieval 语义召回
  ↓
Sparse Retrieval 关键词召回
  ↓
RRF 融合
  ↓
去重
  ↓
返回候选 child chunks
```

为什么这样设计：

```text
Dense 适合语义相似
Sparse 适合关键词精确匹配
Hybrid 能同时覆盖两种情况
```

---

## 4.3 rerank_node

作用：

> 用 Cross-Encoder 精排候选上下文。

流程：

```text
候选 chunks 20 个
  ↓
Cross-Encoder(query, context)
  ↓
打分
  ↓
取 top 5
```

---

## 4.4 generate_sub_answer_node

作用：

> 针对子问题生成局部答案。

要求：

```text
只能基于检索到的上下文回答
必须带引用
上下文不足就说明不足
```

输出：

```json
{
  "sub_task_id": "task_1",
  "sub_answer": "父子分层索引用 child chunk 做精确检索，用 parent chunk 保留完整上下文...",
  "citations": ["doc1.md#section-2"],
  "used_context_ids": ["parent_001", "parent_004"]
}
```

---

## 4.5 confidence_check_node

作用：

> 判断子答案是否可靠。

判断依据：

```text
检索结果数量
rerank 分数
上下文覆盖度
LLM 是否明确说不知道
引用数量
```

输出：

```json
{
  "confidence": 0.82,
  "insufficient_context": false,
  "reason": "检索到多个相关 parent context，且答案有引用。"
}
```

如果低置信度：

```json
{
  "confidence": 0.34,
  "insufficient_context": true,
  "reason": "检索结果为空或与问题相关性较低。"
}
```

---

# 5. State 怎么设计

这是非常关键的工程点。

## 主图 State

```python
from typing import TypedDict, Annotated, List, Dict, Any
import operator

class MainGraphState(TypedDict):
    original_query: str
    rewritten_query: str

    chat_history: List[Dict[str, str]]
    compression_summary: str

    ambiguity_result: Dict[str, Any]
    clarification_question: str
    user_clarification: str

    decomposed_tasks: List[Dict[str, Any]]

    sub_answers: Annotated[List[Dict[str, Any]], operator.add]
    retrieved_contexts: Annotated[List[Dict[str, Any]], operator.add]
    retrieval_debug: Annotated[List[Dict[str, Any]], operator.add]

    final_answer: str

    loop_count: int
    error_messages: Annotated[List[str], operator.add]
```

为什么用 `Annotated + operator.add`？

因为多个子图并行返回结果时，需要自动累积：

```text
sub_answers += 子图结果
retrieved_contexts += 子图上下文
error_messages += 错误信息
```

---

## 子图 State

```python
class SubGraphState(TypedDict):
    sub_task_id: str
    sub_query: str
    rewritten_sub_query: str

    retrieved_chunks: List[Dict[str, Any]]
    reranked_contexts: List[Dict[str, Any]]

    sub_answer: Dict[str, Any]
    confidence: float
    insufficient_context: bool

    retrieval_debug: List[Dict[str, Any]]
    error_messages: List[str]
```

---

# 6. LangGraph 主图伪代码

```python
from langgraph.graph import StateGraph, START, END

graph = StateGraph(MainGraphState)

graph.add_node("memory_check", memory_check_node)
graph.add_node("query_rewrite", query_rewrite_node)
graph.add_node("ambiguity_detection", ambiguity_detection_node)
graph.add_node("clarification", clarification_node)
graph.add_node("task_decomposition", task_decomposition_node)
graph.add_node("sub_retrieval_graph", compiled_subgraph)
graph.add_node("answer_aggregation", answer_aggregation_node)
graph.add_node("fallback", fallback_node)
graph.add_node("memory_update", memory_update_node)

graph.add_edge(START, "memory_check")
graph.add_edge("memory_check", "query_rewrite")
graph.add_edge("query_rewrite", "ambiguity_detection")

graph.add_conditional_edges(
    "ambiguity_detection",
    route_after_ambiguity,
    {
        "clarify": "clarification",
        "decompose": "task_decomposition",
        "fallback": "fallback"
    }
)

graph.add_edge("clarification", "query_rewrite")

graph.add_conditional_edges(
    "task_decomposition",
    dispatch_subtasks,
    ["sub_retrieval_graph"]
)

graph.add_edge("sub_retrieval_graph", "answer_aggregation")
graph.add_edge("answer_aggregation", "memory_update")
graph.add_edge("memory_update", END)
graph.add_edge("fallback", END)

compiled_graph = graph.compile()
```

---

# 7. 子图伪代码

```python
subgraph = StateGraph(SubGraphState)

subgraph.add_node("rewrite_sub_query", rewrite_sub_query_node)
subgraph.add_node("hybrid_retrieve", hybrid_retrieve_node)
subgraph.add_node("rerank", rerank_node)
subgraph.add_node("generate_sub_answer", generate_sub_answer_node)
subgraph.add_node("confidence_check", confidence_check_node)

subgraph.add_edge(START, "rewrite_sub_query")
subgraph.add_edge("rewrite_sub_query", "hybrid_retrieve")
subgraph.add_edge("hybrid_retrieve", "rerank")
subgraph.add_edge("rerank", "generate_sub_answer")
subgraph.add_edge("generate_sub_answer", "confidence_check")
subgraph.add_edge("confidence_check", END)

compiled_subgraph = subgraph.compile()
```

---

# 8. 你这个项目的 Agent 架构重点

你简历里最应该强调这几个点：

## 第一，双层图结构

```text
主图：决策与调度
子图：检索与回答
```

这样说明你不是随便调 LangChain，而是有 workflow 设计。

---

## 第二，复杂问题自动拆解

普通 RAG 一次只查一个 query。

你的系统：

```text
复杂 query → 多个 sub queries → 多个检索 Agent → 聚合答案
```

---

## 第三，Send API 并行检索

这个是 Agentic RAG 的核心加分点：

```text
任务拆解后动态生成多个子任务
每个子任务进入独立子图
结果通过 reducer 聚合
```

---

## 第四，Human-in-the-loop

用户问题不清楚时：

```text
不乱答
先澄清
再检索
```

---

## 第五，Fallback 容错

不要让 Agent 无限循环或者胡编：

```text
loop limit
retrieval empty fallback
low confidence fallback
structured output parse fallback
```

---

# 9. 最适合你的实现顺序

不要一开始就写完整图。按这个顺序：

```text
1. 先实现普通 baseline RAG
   query → retrieve → rerank → answer

2. 实现子图
   sub_query → retrieve → answer → confidence

3. 实现主图基础版
   query_rewrite → task_decomposition → 单个子图 → aggregation

4. 加 Send API
   多个子图并行

5. 加 ambiguity_detection

6. 加 Human-in-the-loop

7. 加 memory compression

8. 加 fallback

9. 接入 Gradio
```

---

# 10. 可以直接给 Codex 的 Agent 架构 Prompt

你可以复制这个给 Codex：

```text
请为我的 Agentic RAG 项目实现 LangGraph 双层 Agent 架构。

系统目标：
构建一个企业知识库问答系统，支持复杂问题拆解、多 Agent 并行检索、答案聚合、Human-in-the-loop 澄清和 fallback 容错。

请严格按照以下架构实现：

一、MainGraph 主图
节点包括：
1. memory_check_node
2. query_rewrite_node
3. ambiguity_detection_node
4. clarification_node
5. task_decomposition_node
6. dispatch_subtasks_node
7. answer_aggregation_node
8. fallback_node
9. memory_update_node

主图职责：
- 管理用户原始问题
- 结合 chat_history 和 compression_summary 重写 query
- 判断问题是否歧义
- 必要时使用 LangGraph interrupt 做 Human-in-the-loop 澄清
- 将复杂问题拆解为 1-5 个子任务
- 使用 LangGraph Send API 并行分发子任务到 SubGraph
- 聚合多个子图返回的 sub_answers 和 retrieved_contexts
- 输出最终答案
- 管理 loop_count 和 error_messages

二、SubGraph 子图
节点包括：
1. rewrite_sub_query_node
2. hybrid_retrieve_node
3. rerank_node
4. generate_sub_answer_node
5. confidence_check_node

子图职责：
- 针对一个 sub_query 独立完成检索生命周期
- 调用 HybridRetriever 做 Dense + Sparse 检索
- 调用 CrossEncoderReranker 做精排
- 基于 reranked_contexts 生成子答案
- 判断 confidence 和 insufficient_context
- 返回 sub_answer、retrieved_contexts、retrieval_debug

三、State 设计
请创建：
- graph/state.py
- graph/main_graph.py
- graph/sub_graph.py
- graph/nodes/*.py

MainGraphState 必须包含：
- original_query
- rewritten_query
- chat_history
- compression_summary
- ambiguity_result
- clarification_question
- user_clarification
- decomposed_tasks
- sub_answers
- retrieved_contexts
- retrieval_debug
- final_answer
- loop_count
- error_messages

SubGraphState 必须包含：
- sub_task_id
- sub_query
- rewritten_sub_query
- retrieved_chunks
- reranked_contexts
- sub_answer
- confidence
- insufficient_context
- retrieval_debug
- error_messages

四、Reducer
对以下字段使用 reducer：
- sub_answers 累积
- retrieved_contexts 累积
- retrieval_debug 累积
- error_messages 累积

五、路由逻辑
实现：
- route_after_ambiguity
- route_after_confidence
- dispatch_subtasks

六、Fallback
实现：
- ambiguous_query_fallback
- retrieval_empty_fallback
- low_confidence_fallback
- llm_parse_error_fallback

七、测试
请写 pytest：
1. 清晰问题不触发澄清
2. 模糊问题触发澄清
3. 简单问题拆成 1 个任务
4. 复杂问题拆成多个任务
5. Send API 能分发多个子任务
6. 子图返回 sub_answer
7. 某个子图失败时主图仍可聚合其他结果
8. 检索为空时走 fallback

要求：
- 不要写成普通 RAG。
- 不要把所有逻辑写在一个函数里。
- 每个 node 都必须是可单独测试的函数。
- 所有 LLM 结构化输出都要有 JSON parse fallback。
- 代码必须适合后续接入 Gradio UI。
```

---

你现在记住一句话就行：

> **这个项目的 Agent 架构不是“一个 Agent 回答问题”，而是“主图负责决策调度，子图负责检索执行，多子图并行，最后聚合答案”。**

这才是你简历里“Agentic 知识库智能问答系统”的核心。