# AGENTS.md（rideSketch V2）

## 项目

骑行路线规划与社区分享平台，V2 采用方案 B 架构：

- `backend/`：Spring Boot 3.5 / Java 17，业务 API + JWT + SSE 网关（**不包含 LLM 逻辑**）
- `agent-service/`：Python 3.11 FastAPI，对话编排与工具执行（调用 backend `/api/v2/*`）
- `frontend/`：Vue3 + TS + Vite + Element Plus
- 数据：本地默认 H2，MySQL 8 使用 mysql profile（库 ridesketch，表前缀 app_）
- 模型：Ollama（默认 qwen3:8b），走 OpenAI 兼容接口；agent-service 通过环境变量 `OLLAMA_BASE` / `OLLAMA_MODEL` 配置
- 地图：天地图 WMTS + 地名查询，Java 路网规划。密钥只在环境变量或忽略的本地配置中设置。

## 常用命令

```bash
./start.cmd -Build                           # Windows 打包并启动，JDK 17+
cd backend && .\mvnw.cmd spring-boot:run        # :8080，Swagger 在 /swagger-ui.html
cd agent-service && .\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8000
cd frontend && npm run dev                      # :5173，/api 代理到 :8080
```

## 约定

- 后端包结构：`controller → application/service → domain → infrastructure(mapper)`，禁止 controller 直接操作 mapper。
- API 前缀 `/api/v2`，统一返回 `{success, message, data}`；错误用 `BusinessException` + 全局异常处理。
- 社区模块暂缓；新功能先补 README 状态表再实现。
- Agent 工具一律通过 backend 业务 API 执行，不在 agent-service 里直接访问数据库。
- 提交信息用中文、描述性；每个可运行里程碑后 push origin main。
- 旧版代码在 `D:\IdeaProjects\rideSketch_v1_20260903`，重构时可查阅。
