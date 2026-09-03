# RideSketch · 骑迹

中文骑行与步行路书工作台。输入一段话、选择地点或点击地图，即可生成沿道路计算的轨迹。地图、途经点、分段说明和海拔剖面共用一份路书。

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
| 模型对话 | 可选 Python 服务 + Ollama。模型通过工具调用 Java 规划路线，结果直接显示在地图上。模型不可用时仍可使用快捷规划 |
| 社区、检索增强 | 暂缓 |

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
- `agent-service/` 使用 Python 3.11、FastAPI 和 httpx。它仅经 Java 业务 API 使用工具。记忆按用户、随机会话和地图模式隔离，保存在进程内，最多保留 256 个会话，每个 12 条消息。

**启用可选模型对话**。先启动 Java 和支持流式工具调用的 Ollama 模型，在另一个终端执行以下命令。通过 `OLLAMA_BASE`、`OLLAMA_MODEL`、`BACKEND_URL` 和 Java 侧的 `AGENT_URL` 可修改服务地址或模型。

```powershell
cd agent-service
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
$env:OLLAMA_MODEL = 'qwen3:8b'
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

在「AI 路书助手」右侧切换到「模型对话」。模型和服务未随安装包分发。Agent 健康检查位于 [服务状态](http://127.0.0.1:8000/health)。

**数据库与登录**。默认 H2 启动时幂等初始化表。如需使用已有 MySQL 8，在目标数据库执行 `scripts/init.sql` 建立缺少的表，并设置 `SPRING_PROFILES_ACTIVE=mysql`、`DB_URL`、`DB_USER`、`DB_PASSWORD`。两个数据库的数据互不迁移。未指定 `JWT_SECRET` 时每次启动使用临时签名密钥，重启后要重新登录。需要保持登录时通过环境变量传入独立随机密钥，至少 32 字节。

## 接口与验证

查看 [Swagger UI](http://127.0.0.1:8080/swagger-ui.html)。接口前缀为 `/api/v2`。请求、响应坐标顺序为经度、纬度。普通接口返回 `{success,message,data}`，调用端需检查 `success`。

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/health` | Java 服务状态 |
| GET | `/map/client`、`/map/geocode`、`/map/regeo`、`/map/search` | 地图可用性、地理编码、逆编码和地点搜索 |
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
