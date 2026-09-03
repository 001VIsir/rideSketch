# 内置路网与离线数据

## 来源与许可

- 地图与道路数据 © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright)，来源为 [Geofabrik 浙江省提取文件](https://download.geofabrik.de/asia/china/zhejiang/index.html) `zhejiang-261223.osm.pbf` 和 [北京提取文件](https://download.geofabrik.de/asia/china/beijing.html) `beijing-latest.osm.pbf`（2026-12-24 获取），以及 [上海提取文件](https://download.geofabrik.de/asia/china/shanghai/index.html) `shanghai-261228.osm.pbf` 和 [广西提取文件](https://download.geofabrik.de/asia/china/guangxi/index.html) `guangxi-261228.osm.pbf`（2026-12-29 获取，广西文件裁剪至南宁）。路网数据库、裁剪及衍生地理数据按 [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/) 提供。
- 高程来自 Mapzen [Terrain Tiles](https://registry.opendata.aws/terrain-tiles/) 的 Skadi 高程瓦片 N30E120、N39E116、N40E116，访问日期 2026-12-24。上海和南宁另使用 N31E121 与 N22E108，访问日期 2026-12-29。见 [数据来源与署名](https://github.com/tilezen/joerd/blob/master/docs/attribution.md)。
- 路网数据库位于 `backend/src/main/resources/{区域}.bin.gz`，简化底图为 `frontend/public/{区域}.svg`，城市注记数据位于 `frontend/src/utils/{区域}.json`（西湖的精选注记位于 `cartography.ts`）。区域文件名为 `westlake`、`beijing`、`shanghai` 和 `nanning`。这些数据均随源码提供，运行时无需连接上述站点。在线底图选项为天地图，未打包天地图瓦片或在线查询结果。

## 数据格式与重新生成

西湖范围为东经 120.08 到 120.21，北纬 30.19 到 30.305。北京范围为东经 116.23 到 116.49，北纬 39.85 到 40.055。上海范围为东经 121.34 到 121.59，北纬 31.14 到 31.33。南宁范围为东经 108.19 到 108.50，北纬 22.71 到 22.93。四个区域都可使用本地生成的简化底图。城市注记取自 OSM 站点、景点和路名，在线底图使用天地图。坐标使用 WGS84。仅在更新数据时需要 Python 和以下依赖。

```sh
python -m pip install osmium numpy scipy shapely contourpy
python scripts/build_network.py westlake zhejiang-261223.osm.pbf N30E120.hgt.gz
python scripts/build_network.py beijing beijing-latest.osm.pbf N39E116.hgt.gz N40E116.hgt.gz
python scripts/build_network.py shanghai shanghai-261228.osm.pbf N31E121.hgt.gz
python scripts/build_network.py nanning guangxi-261228.osm.pbf N22E108.hgt.gz
```

构建时可先用 osmium 提取包含目标区域和周边缓冲带的子集，加快生成。西湖数据使用西南角 (120.04, 30.16) 与东北角 (120.25, 30.34) 围成的缓冲区，保留相关多边形及反向引用。OSM 数据更新会改变可通行道路和实际测距。里程回归测试使用区间断言。

二进制内容按大端序写入，Gzip 压缩。

1. 两个 32 位整数分别记录节点数、边数。
2. 每个节点包含 32 位经度、纬度整数，各以百万分之一度为单位，随后是 16 位有符号高程，单位为分米。
3. 32 位道路名称数，每条名称以 16 位无符号字节数和 UTF-8 正文编码。
4. 每条边包含两个 32 位节点下标、8 位通行标记（位 0 骑行、位 1 步行、位 2 为图案匹配避开的门禁路段）、8 位道路代价系数（乘以 100 后存储）和 16 位道路名称下标。

地图构建命令加 `--map-only` 可复用已有路网，仅重建底图和相应城市的注记。图案匹配对骑行边构建 20 米格网，排除触及已标明的非公开门禁、部分通行障碍及禁止骑行节点的路段，优先靠近有名称的道路，自动选址时避开北京中心的一块区域（东经 116.372–116.405，北纬 39.897–39.926）。这是规划偏好，不能作为限行边界。候选路线按沿线距离偏差、道路代价、里程误差与重复路段排序。

## 适用范围

离线路网按通行模式分别保留最大强连通分量。路段遵循数据内已处理的单行、步行、骑行和访问限制。未涵盖所有条件限行、转向限制、临时封路或施工。地图标注仅作位置参考，路书中的途经点匹配至附近道路节点，最远 500 米。高程经过平滑与插值处理，会受地形分辨率、桥梁及建筑物影响。离线路书用于出行前规划，请勿将估算里程、爬升和通行情况作为实时导航依据。
