# 医疗设备运维 AI Agent 平台

Spring Boot 3 + Java 21 + Maven 多模块项目。面向放疗OIS/医疗器械设备运维的 AI Agent 智能诊断平台。

## 快速启动

### 1. 启动依赖服务

```bash
docker compose up -d
# PostgreSQL :5432  Redis :6379  Jaeger UI :16686  Prometheus :9090
```

### 2. 配置 API Key 及 JWT Secret

```bash
export MINIMAX_API_KEY=your-minimax-token       # 首选模型，chat + embedding
export ANTHROPIC_API_KEY=sk-ant-xxxxxxxx        # 降级备用
export JWT_SECRET=your-256-bit-base64-secret    # 生产必须设置，本地开发有默认值
# 或者编辑 platform-api/src/main/resources/application.yml
```

### 3. 构建并启动

```bash
cd medical-device-ai-platform
mvn clean package -DskipTests
java -jar platform-api/target/platform-api-1.0.0-SNAPSHOT.jar
```

服务启动后访问：
- API 文档: http://localhost:8080/swagger-ui.html
- Jaeger 追踪: http://localhost:16686
- Prometheus 指标: http://localhost:9090

---

## 模块说明

| 模块 | 说明 |
|------|------|
| `platform-common` | 共享 DTO / 枚举 / 异常 / 工具类 |
| `platform-security` | JWT + RBAC + 输入护栏（提示注入检测） |
| `platform-persistence` | JPA 实体 + Flyway 迁移 + Repository |
| `platform-llm-core` | LLMProvider 抽象层，支持 MiniMax / Claude / OpenAI 可插拔切换 |
| `platform-rag` | 文档入库 → Embedding → pgvector + BM25 混合检索 → RRF 重排 |
| `platform-tool-engine` | `@AgentTool` 注册框架 + 执行管道（权限/限流/幂等/熔断/审批） |
| `platform-memory` | 短期（Redis 会话）+ 长期（PostgreSQL 语义记忆） |
| `platform-agent-runtime` | Agent FSM：Router → Planner → Supervisor → Executor → Reflection |
| `platform-audit` | 不可篡改审计日志 + OpenTelemetry Trace + Micrometer 指标 |
| `platform-api` | Spring Boot 启动入口 + REST API + WebSocket 推流 |

---

## 核心 API

### 获取 JWT Token（演示用）
```bash
curl -X POST http://localhost:8080/api/auth/token \
  -H "Content-Type: application/json" \
  -d '{"userId":"engineer01","role":"ENGINEER"}'
```

### 提交智能诊断请求
```bash
TOKEN=<上一步获取的token>

curl -X POST http://localhost:8080/api/agent/diagnose \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "deviceId": "OIS-001",
    "alertId": "ALT-2026-001",
    "userMessage": "治疗计划系统无法连接TPS数据库，出现Connection refused错误"
  }'
```

### 查询会话完整追踪
```bash
curl http://localhost:8080/api/agent/sessions/{sessionId}/trace \
  -H "Authorization: Bearer $TOKEN"
```

### 上传知识库文档
```bash
curl -X POST http://localhost:8080/api/knowledge/ingest \
  -H "Authorization: Bearer $TOKEN" \
  -F "file=@TPS故障排查SOP.pdf" \
  -F "docType=SOP" \
  -F "title=TPS数据库连接故障处理流程"
```

### 查询审批任务
```bash
# 查询所有待审批任务
curl http://localhost:8080/api/approvals \
  -H "Authorization: Bearer $TOKEN"

# 查询全部审批（含历史）
curl "http://localhost:8080/api/approvals?pendingOnly=false" \
  -H "Authorization: Bearer $TOKEN"

# 查询单个审批详情
curl http://localhost:8080/api/approvals/{approvalId} \
  -H "Authorization: Bearer $TOKEN"
```

### 审批高风险操作
```bash
# 批准
curl -X POST http://localhost:8080/api/approvals/{approvalId}/approve \
  -H "Authorization: Bearer $TOKEN"

# 拒绝
curl -X POST http://localhost:8080/api/approvals/{approvalId}/reject \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"reason":"非维护时段，暂不允许重启服务"}'
```

---

## 内置工具列表

| 工具名 | 风险级别 | 需审批 | 说明 |
|--------|---------|-------|------|
| `get_device_info` | NONE | N | 查询设备基本信息 |
| `get_device_status` | NONE | N | 查询设备状态和心跳 |
| `list_alerts` | NONE | N | 查询活跃告警列表 |
| `get_alert_timeline` | NONE | N | 获取告警时间线 |
| `search_logs` | NONE | N | 搜索错误日志 |
| `query_metrics` | NONE | N | 查询性能指标 |
| `search_sop` | NONE | N | 检索SOP文档 |
| `search_history_cases` | NONE | N | 检索历史故障案例 |
| `search_knowledge` | NONE | N | 全库综合检索 |
| `create_ticket` | LOW | N | 创建运维工单 |
| `update_ticket` | LOW | N | 更新工单状态 |
| `restart_service` | HIGH | **Y** | 重启服务（需人工审批） |
| `rollback_config` | HIGH | **Y** | 回滚配置（需人工审批） |

---

## Agent 执行链路

```
用户请求
  ↓
RouterAgent      意图识别 → AI_AGENT / TRADITIONAL_UI / HUMAN_ESCALATION
  ↓
KnowledgeAgent   RAG检索SOP/历史案例 + 长期记忆召回
  ↓
PlannerAgent     LLM生成执行计划（List<PlanStep>，最多8步）
  ↓
SupervisorAgent  执行循环（最多10轮）
  ├── ExecutorAgent   调用 ToolExecutor（含 RBAC/限流/幂等/熔断）
  ├── ReflectionEngine 自检：继续/完成/失败
  └── (高风险) → APPROVAL_WAIT → 等待人工审批 → 继续
  ↓
Synthesizer      LLM合成带引用的结构化诊断结论
  ↓
AgentResponse    { conclusion, citations, traceId, executedTools }
```

---

## 多模型降级链

```
MiniMax-M2.7 (主)
  → Claude claude-opus-4-6
  → OpenAI GPT-4o
```

向量嵌入优先级：`MiniMax embo-01 (1536维) → OpenAI text-embedding-3-small`

在 `application.yml` 中开启对应模型：
```yaml
app.llm.minimax.enabled: true    # 已默认开启
app.llm.claude.enabled: true     # 已默认开启
app.llm.openai.enabled: true     # 默认关闭
```

设置对应 API Key（环境变量）：
```bash
export MINIMAX_API_KEY=xxx
export ANTHROPIC_API_KEY=sk-ant-xxx
export OPENAI_API_KEY=sk-xxx     # 可选
```

---

## 审计与可观测

- **不可篡改审计日志**：`audit_log` 表按月分区，数据库 RULE 禁止 UPDATE/DELETE
- **全链路追踪**：每次 Agent 运行生成唯一 `traceId`，通过 OTLP 推送至 Jaeger
- **指标**：`agent.task.total` / `agent.tool.calls` / `agent.llm.calls` / `agent.approval.requested` 通过 Prometheus 采集，已在 AgentOrchestrator / ToolExecutor / LLMRouter 各调用点接入
- **WebSocket 实时推流**：`ws://localhost:8080/ws/agent/{sessionId}` 接收 Agent 状态更新
