# RideSketch · 骑迹

中文骑行与步行路书工作台。输入一段话、选择地点或点击地图，即可生成沿道路计算的轨迹。地图、途经点、分段说明和海拔剖面共用一份路书。

## 试用路书 Agent

保留原来的快捷规划。需要连续追问、比较多个城市或查询产品规则时，可在源码版使用路书 Agent。先准备 JDK 17、Node.js 22.12+ 和 Python 3.11。Windows 下首次执行以下命令。已有项目虚拟环境时可以跳过第一行。构建前请先关闭旧的路书进程。

```powershell
python -m venv agent-service\.venv
.\agent-service\.venv\Scripts\python.exe -m pip install -r agent-service\requirements.txt
# 使用已按下文配置的 DeepSeek 密钥
.\start.cmd -Build -Agent
```

下次启动用 `.\start.cmd -Agent`。本地 Ollama 可用 `.\start.cmd -Agent -Provider ollama`，默认模型为 `qwen3:8b`，需支持流式工具调用。不加 `-Agent` 只运行 Java 工作台。默认服务仅监听本机，可用 `-Port` 和 `-AgentPort` 修改端口。

在 [路线规划](http://127.0.0.1:8080/map) 左上角点击「快捷规划」，切换到「路书 Agent」。在同一会话依次尝试以下请求。

1. 比较上海和南宁的小狗环线，选最接近 18 公里的。展开「查看依据」核对每座城市的实际里程，地图只显示选中的一条。
2. 只换成杭州试试，其余条件不变。检查图案和目标里程是否保留。
3. 查一下产品指南，图案骑行可以指定起点吗？展开查看原文，地图保留上一次结果。

Agent 模式支持五种内置图案，任意自定义轮廓仍由「图案骑行」页生成。选择 DeepSeek 时，对话、近期历史、相关工具摘要和检索片段会发给该模型服务，可能产生费用。摘要可能有地名和查询得到的坐标。程序不会把整条轨迹或登录凭证放入模型上下文。请勿在对话中输入密钥或隐私信息。

![路书 Agent 展示上海和南宁的两次试算结果及最终路线](docs/examples/Agent-Comparison.png)

## 直接体验

Windows 已安装 JDK 17 或更高版本时，从发布包解压到可写目录，双击 `start.cmd`。启动后打开 [路线规划](http://127.0.0.1:8080/map)。同一目录也可执行 `java -jar RideSketch.jar --server.address=127.0.0.1`。本地数据在工作目录的 `.ridesketch` 中。关闭启动窗口或按 Ctrl+C 可停止服务。

源码目录内执行以下命令。首次编译需要 JDK 17、Node.js 22.12+、npm 和网络，使用项目自带的 Maven Wrapper。后续启动会复用 JAR，修改代码后请用 `-Build` 重新编译。

```powershell
.\start.cmd -Build
.\start.cmd
.\start.cmd -Port 8090
```

默认使用内置 H2 文件库和西湖离线地图。可以直接尝试以下操作。

- 输入「从断桥经曲院风荷骑到雷峰塔」或「从断桥出发，骑 15 公里左右」。
- 输入「我想在上海骑一个小狗图案」或「我想在南宁骑一个小狗图案」。本机启动后可打开[上海环线](http://127.0.0.1:8080/map?tour=shanghai-dog)、[南宁环线](http://127.0.0.1:8080/map?tour=nanning-dog)、[杭州环线](http://127.0.0.1:8080/map?tour=hangzhou-dog)和[北京环线](http://127.0.0.1:8080/map?tour=beijing-dog)。示例链接使用本地轮廓和路网，不消耗 AI 额度。
- 输入「轻松骑 1 小时」，比较不同路线的里程和爬升。点击路线点可替换或删除，拖动可排序。反转路线会按反方向重新寻路。
- 移动鼠标查看海拔剖面对应的位置，打开「分段路书」查看道路和距离。保存路书后，在「我的路书」重新打开，或导出 GPX 1.1。

## 小狗骑行示例

同一只小狗在不同城市会沿不同街道闭合。以下示例以 18 公里为目标，按 15 km/h 估时，不含等灯或休息。轨迹已对照内置骑行路网核验，未实地骑行。

| 城市 | 起终点 | 里程 | 预计用时 | 下载 |
| --- | --- | ---: | ---: | --- |
| [上海](docs/examples/Shanghai-Dog.png) | 东宝兴路 | 18.5 km | 74 分钟 | [GPX](docs/examples/Shanghai-Dog.gpx) |
| [南宁](docs/examples/Nanning-Dog.png) | 茶花园路 | 16.6 km | 66 分钟 | [GPX](docs/examples/Nanning-Dog.gpx) |
| [杭州](docs/examples/Hangzhou-Dog.png) | 文二路 | 18.0 km | 72 分钟 | [GPX](docs/examples/Hangzhou-Dog.gpx) |
| [北京](docs/examples/Beijing-Dog.png) | 东直门外大街 | 17.6 km | 70 分钟 | [GPX](docs/examples/Beijing-Dog.gpx) |

![上海小狗骑行环线，东宝兴路起终点](docs/examples/Shanghai-Dog.png)

底图和道路 © OpenStreetMap contributors，数据许可和高程来源见[数据说明](docs/data.md)。

## 功能状态

| 功能 | 使用条件与范围 |
| --- | --- |
| 快捷规划 | Java 本地规则解析地名、途经点、往返、骑行和步行。西湖环线推荐按目标时间或里程对比候选路线，允许偏差，过大时返回提示 |
| 在线地图 | 天地图矢量与影像底图及中文注记，支持开关地名、选点、缩放、查看全程 |
| 路网 | Java A* 分别使用骑行与步行有向图。内置杭州西湖、北京、上海和南宁部分城区路网。区域外可配置自建 GraphHopper |
| 路书 | 2–10 个地点，分段与累计里程、预计用时、内置高程、轨迹导出 |
| AI 图案路书 | 可选 DeepSeek 理解描述并选择或生成轮廓。Java 在北京、杭州、上海和南宁的内置城区路网中搜索闭合骑行路线，支持分段、保存与 GPX 导出 |
| 图案骑行 | 本地支持小狗、心形、圆形、五角星和兔子。地图虚线预览可移动，生成实线时在所选区域内自动搜索起点，支持旋转和目标里程。默认角度匹配较差时会尝试附近的街道朝向 |
| 个人路书 | 游客在当前浏览器按站点存储。注册登录后存入对应账号的后端数据库，游客数据不会自动上传 |
| 路书 Agent | LangGraph 编排 DeepSeek 或 Ollama，通过 Java API 规划图案、比较候选、检索指南，支持多轮会话与 SSE 工具轨迹 |
| 社区 | 暂缓 |

## 用文字设计骑行图案

在[图案骑行](http://127.0.0.1:8080/patterns)选择北京、杭州、上海或南宁，输入「一条尾巴朝右的小鲸鱼」，再点击「AI 生成骑行路书」。也可直接从路线页输入「在北京骑一个 20 公里的皇冠图案」。只写「杭州」时使用以西湖为中心的内置杭州路网，覆盖范围见[数据说明](docs/data.md)。未指定区域的文字快捷规划默认北京，图案页以所选区域为准。文字中的明确里程优先。图案范围为 5–36 公里，较复杂的图形建议从 18 公里左右开始。

- 「DeepSeek 选形」表示模型理解需求并选用已有轮廓。「DeepSeek 绘制」表示模型给出了新的二维轮廓。直接点击模板生成不调用模型。
- Windows 下安装 Python 3.11，执行以下命令输入密钥并重启。也可以通过 `DEEPSEEK_API_KEY` 环境变量提供密钥。请使用自己的密钥，勿提交到仓库或放入浏览器。模型接入参考 [DeepSeek API 文档](https://api-docs.deepseek.com/zh-cn/)。

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\set-deepseek.ps1
.\start.cmd
```

密钥通过 Windows DPAPI 保存在当前账户的 `%LOCALAPPDATA%\RideSketch\deepseek.dpapi`。更新时重新运行设置脚本。移除此文件并清除对应环境变量后重启即可停用。环境变量优先。启动脚本检测到密钥与 Python 时自动启用，终端显示 `DeepSeek pattern design enabled.`。适配器只用 Python 标准库，无须单独启动 FastAPI 或 Ollama。IDE 直接运行后端时，还须配置 `APP_OUTLINE_PYTHON` 和 `APP_OUTLINE_SCRIPT` 指向 Python 可执行文件和 `agent-service/app/outline.py` 的绝对路径。

图案文字会提交给 DeepSeek，可能产生 API 费用。默认模型为 `deepseek-flash`，可通过 `DEEPSEEK_MODEL` 修改。仅发送图案描述，不附带路书、登录凭据或路网数据。成功的识别结果最多在进程中缓存 64 条。建议仅监听本机，公网部署需要给生成接口添加访问控制和额度限制。

Java 会检查轮廓、自交和取值范围，在多个街区尝试不同位置、大小和角度，再沿有向骑行道路计算闭环。路网形状会影响图案相似度和实际里程，匹配不足时会提示调整。路线点用于定位，改动图案请重新生成。地图没有完整的门禁、施工和转向限制，出行前请核实道路通行条件。

## 天地图配置

在地图右上角图层菜单选择「天地图设置」。可填写**浏览器端**密钥，仅保存在当前标签页的 sessionStorage。设置后可切换矢量、影像和注记。长期配置可填写环境变量，或编辑源码版的 `backend/ridesketch-local.properties`。发布包的配置文件放在 JAR 同一目录，模板为 `ridesketch-local.properties.example`。

| 环境变量 | 本地配置项 | 用途 |
| --- | --- | --- |
| `TIANDITU_WEB_TK` | `app.tianditu.web-token` | 浏览器端密钥。配置后进入页面默认加载天地图，可按应用限制授权域名 |
| `TIANDITU_SERVER_TK` | `app.tianditu.server-token` | 服务端密钥。Java 调用地理编码、逆地理编码和 POI 搜索，不下发浏览器 |
| `GRAPHHOPPER_URL` | `app.routing.graphhopper-url` | 可选自建路由服务的根地址，例如 `http://127.0.0.1:8989`，要求已导入目标区域并启用 bike、foot 两种 profile |

浏览器端和服务端密钥在 [天地图控制台](https://console.tianditu.gov.cn/) 分别申请。修改后端配置后需重启。未配置底图密钥时，在四个内置区域使用离线地图，不向在线地图服务发请求。只配置浏览器密钥时可点击选点，西湖内置地名和「从北京天安门经北海公园到颐和园」示例也可用。更多地址需服务端密钥。地点可能重名，建议明确首站城市。

底图和路线计算分别配置。区域外路线只在设置了自建路由地址后才会发送坐标。当前每个路段使用 [GraphHopper 路径接口](https://docs.graphhopper.com/openapi/routing/getroute) 的骑行或步行模式。系统不会用驾车路线或直线替代不可用的骑行道路。内置范围、地图数据来源、分辨率、重新构建步骤见 [数据说明](docs/data.md)。

## 架构与开发

- `backend/` 使用 Spring Boot 3.5、Java 17、MyBatis-Plus、Spring Security 和 JWT。控制器处理 HTTP，服务层负责地点解析、路网选择、A*、分段聚合和持久化。JAR 内置 Vue 构建结果。
- `frontend/` 使用 Vue 3、TypeScript、Vite、Leaflet 和 Element Plus。开发时在该目录执行 `npm ci`、`npm run dev`，访问 [Vite](http://127.0.0.1:5173)，请求转发到本地 8080。
- `agent-service/` 使用 Python 3.11、FastAPI、LangGraph、LangChain Core、Pydantic 和 httpx。模型依据工具观察结果决定继续查询、纠正参数或回答。Java 提供只读业务接口、SSE 网关和检索索引。详见[编排代码](agent-service/app/chat.py)和[工具定义](agent-service/app/tools.py)。

### 路书 Agent 如何工作

```mermaid
flowchart LR
    A[用户消息与近期历史] --> B[模型决策]
    B -->|工具调用| C[白名单与参数校验]
    C --> D[Java API 执行并返回摘要]
    C -->|无效参数或重复调用| E[核对候选与调用预算]
    D --> E
    E -->|继续| B
    E -->|达到上限| F[输出已有结果]
    B -->|回答完成| F
```

| 工具 | 后端 API | 用途 |
| --- | --- | --- |
| `plan_pattern` | `POST /routes/pattern/ride` | 按城市、模板、目标里程及角度试算。对相同图案和目标里程，按实际距离的绝对误差最小值选择一条返回地图 |
| `plan_roadbook` | `POST /roadbooks/plan` | 普通骑行、步行与途经点路线 |
| `geocode_address` | `GET /map/geocode` | 仅天地图模式开放，需要天地图服务端密钥 |
| `search_guide` | `GET /roadbooks/guide` | 检索产品规则并把相关原文交给模型和前端 |

**检索增强**使用 [Java Lucene 索引](backend/src/main/java/org/ridesketch/service/GuideSearch.java)。启动时按二级标题切分[本地指南](backend/src/main/resources/guide.md)，用 CJKAnalyzer 分词，以 BM25 检索，标题权重为正文的两倍。最多返回两条匹配原文，未命中返回空列表。知识库限于产品说明，不含实时路况。

**状态和限制**按用户、会话和初始地图模式隔离。进程内最多保留 256 个会话，每个最近 12 条消息。重启后清空，不支持跨实例同步。同一会话一次执行一轮对话。默认最多 4 轮工具调用、合计 8 次，重复参数不重复请求 Java，整轮超时为 110 秒。模型总结出现 HTTP 或格式异常时，若已经有选中的路线，则保留试算结果并提示用户。工具权限不含保存、删除或导出。模型决定是否调用及调用哪些工具，仍有漏调风险。

独立启动 FastAPI 时，默认使用 Ollama，可通过 `AGENT_MODEL_PROVIDER=deepseek` 和 `DEEPSEEK_API_KEY` 切换。可调整 `OLLAMA_BASE`、`OLLAMA_MODEL`、`BACKEND_URL`、`MAX_TOOL_ROUNDS` 及 Java 的 `AGENT_URL`。默认直连，DeepSeek 需要系统代理时设置 `AGENT_TRUST_PROXY=1`。单进程运行命令如下。

```powershell
cd agent-service
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

查看 [Agent 健康状态](http://127.0.0.1:8000/health)。以下命令通过 Java 网关验证真实模型的三轮会话，会调用已配置的模型。常规单元测试不产生模型请求。

```powershell
# 在仓库根目录，保持两个服务运行
.\agent-service\.venv\Scripts\python.exe agent-service\eval_agent.py
```

**数据库与登录**。默认 H2 启动时幂等初始化表。如需使用已有 MySQL 8，在目标数据库执行 `scripts/init.sql` 建立缺少的表，并设置 `SPRING_PROFILES_ACTIVE=mysql`、`DB_URL`、`DB_USER`、`DB_PASSWORD`。两个数据库的数据互不迁移。未指定 `JWT_SECRET` 时每次启动使用临时签名密钥，重启后要重新登录。需要保持登录时通过环境变量传入独立随机密钥，至少 32 字节。

## 接口与验证

查看 [Swagger UI](http://127.0.0.1:8080/swagger-ui.html)。接口前缀为 `/api/v2`。请求、响应坐标顺序为经度、纬度。普通接口返回 `{success,message,data}`，调用端需检查 `success`。

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/health` | Java 服务状态 |
| GET | `/map/client`、`/map/geocode`、`/map/regeo`、`/map/search` | 地图可用性、地理编码、逆编码和地点搜索 |
| GET | `/roadbooks/guide?q=指定起点` | 指南全文检索，最多返回两条原文 |
| GET | `/roadbooks/places` | 西湖可选地标 |
| POST | `/roadbooks/plan` | 传入 provider、mode 和 stops 或 prompt，生成完整路书 |
| POST | `/roadbooks/gpx` | 请求体为完整路书，返回 GPX XML 字符串 |
| GET / POST / DELETE | `/roadbooks`、`/roadbooks/{id}` | 当前用户的路书列表、保存、按 ID 删除 |
| GET / POST | `/routes/riding`、`/routes/walking`、`/routes/plan` | 原坐标接口，途经点使用分号隔开 |
| GET / POST | `/routes/patterns`、`/routes/pattern` | 图案模板、图形生成 |
| POST / GET | `/auth/register`、`/auth/login`、`/auth/me` | 账户管理 |
| POST | `/routes/pattern/ride` | 传入 `city` 和 `pattern` 或 `description`，可选 `distanceKm`、`rotateDeg`，返回贴合道路的图案路书 |
| POST | `/agent/chat` | SSE，包含 meta、tool_start、tool_end、route、token、error、done 事件 |

```json
{"provider":"westlake","mode":"riding","prompt":"从断桥出发骑行15公里"}
```

```json
{"provider":"tianditu","mode":"walking","stops":["北京天安门","北海公园"]}
```

```powershell
# 前端测试、类型检查、构建、Java 测试与打包
.\start.cmd -PackageOnly
# 可选对话服务的测试
cd agent-service
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
```

内置路线用时按骑行 15 km/h 或步行 4.5 km/h 估算。轨迹点会匹配附近道路，图上显示的是路网位置。临时管制、施工、桥梁高差和部分转向限制可能无法反映，路书仅适用于出行前规划。
