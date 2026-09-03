package org.ridesketch.service;

import lombok.RequiredArgsConstructor;
import org.ridesketch.common.BusinessException;
import org.ridesketch.domain.*;
import org.ridesketch.dto.BookRequest;
import org.ridesketch.dto.ArtRequest;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class BookPlanner {
    private final RouteService routes;
    private final MapService maps;
    private final ArtPlanner art;
    // WGS84 access points near roads, not centroids inside parks.
    private static final List<Place> PLACES = List.of(
            new Place("湖滨公园", 120.15740,30.25233), new Place("断桥残雪",120.14760,30.26168),
            new Place("曲院风荷",120.12612,30.25162), new Place("花港观鱼",120.13153,30.23259),
            new Place("雷峰塔",120.14502,30.23213), new Place("柳浪闻莺",120.15402,30.24192),
            new Place("岳王庙",120.1291,30.25456), new Place("龙井村",120.10204,30.22047),
            new Place("灵隐寺",120.09813,30.24292), new Place("茅家埠",120.11972,30.24115),
            new Place("满觉陇",120.12259,30.22124), new Place("太子湾公园",120.13736,30.22887),
            new Place("杭州动物园",120.13046,30.21568), new Place("六和塔",120.12970,30.19939),
            new Place("九溪烟树",120.10854,30.20462), new Place("武林广场",120.15970,30.27495),
            new Place("龙翔桥",120.15948,30.25711), new Place("黄龙体育中心",120.12454,30.27114),
            new Place("浙江大学玉泉校区",120.11693,30.26447), new Place("杭州植物园",120.1170,30.25349),
            new Place("孤山",120.13778,30.25419), new Place("白堤",120.14128,30.25457),
            new Place("苏堤",120.13086,30.25396), new Place("杨公堤",120.12785,30.24236),
            new Place("长桥公园",120.14852,30.23239), new Place("杭州少年宫",120.15145,30.26293),
            new Place("涌金门",120.15614,30.24975), new Place("黄龙洞",120.13450,30.26742),
            new Place("杭州站",120.1776,30.2455), new Place("一公园",120.15792,30.25261));
    private static final List<String> LOOP = List.of("湖滨公园", "断桥残雪", "曲院风荷", "花港观鱼", "雷峰塔", "湖滨公园");
    private static final List<String> HILLS = List.of("曲院风荷", "茅家埠", "龙井村", "满觉陇", "太子湾公园", "曲院风荷");
    private static final Pattern COORDINATES = Pattern.compile("[-+]?\\d+(?:\\.\\d+)?\\s*[,，]\\s*[-+]?\\d+(?:\\.\\d+)?");
    private static final Pattern LANDMARK = Pattern.compile(String.join("|", PLACES.stream().map(Place::name).toList())
            + "|断桥|龙井|湖滨|雷峰塔公园|浙大玉泉|植物园|虎跑动物园");

    private static final Pattern BUDGET = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(公里|千米|km|小时|分钟)", Pattern.CASE_INSENSITIVE);
    private static final List<List<String>> TOURS = List.of(
            LOOP.subList(0, LOOP.size() - 1), HILLS.subList(0, HILLS.size() - 1),
            List.of("龙翔桥", "武林广场", "杭州少年宫"),
            List.of("涌金门", "柳浪闻莺", "雷峰塔"),
            List.of("黄龙洞", "岳王庙", "孤山"),
            List.of("曲院风荷", "茅家埠", "花港观鱼"),
            List.of("黄龙体育中心", "浙江大学玉泉校区", "岳王庙", "断桥残雪"),
            List.of("武林广场", "黄龙体育中心", "曲院风荷", "太子湾公园", "雷峰塔"),
            List.of("断桥残雪", "曲院风荷", "龙井村", "满觉陇", "雷峰塔"),
            List.of("断桥残雪", "灵隐寺", "龙井村", "满觉陇", "六和塔", "雷峰塔"),
            List.of("黄龙体育中心", "杭州植物园", "灵隐寺", "九溪烟树", "六和塔", "雷峰塔", "湖滨公园")
    );

    public List<Place> places() {
        return PLACES;
    }

    public Roadbook plan(BookRequest req) {
        boolean local = "westlake".equals(req.provider());
        String prompt = req.prompt() == null ? "" : req.prompt().trim();
        if (ArtPlanner.accepts(prompt)) {
            if (prompt.matches(".*(步行|徒步|走路|散步).*")) throw new BusinessException("图案路书目前仅支持骑行");
            return art.plan(new ArtRequest(prompt.contains("西湖") ? "西湖" : "北京",null,prompt,null,null));
        }
        boolean lakePrompt = local || prompt.matches(".*(环西湖|环湖|龙井爬坡|轻松骑).*")
                || LANDMARK.matcher(prompt).results().limit(2).count() == 2;
        boolean walking = prompt.isEmpty() ? req.mode().equals("walking")
                : prompt.matches(".*(步行|徒步|走路|散步).*") ||
                    (!prompt.matches(".*(骑|单车).*") && req.mode().equals("walking"));
        var budget = BUDGET.matcher(prompt);
        if ((local || lakePrompt || LANDMARK.matcher(prompt).find()) && budget.find()) {
            var matches = LANDMARK.matcher(prompt).results().map(m -> landmark(m.group())).toList();
            if (matches.size() <= 1) {
                if (matches.isEmpty() && prompt.contains("从"))
                    throw new BusinessException("未识别起点，请选择西湖离线地点或切换天地图");
                double amount = Double.parseDouble(budget.group(1));
                double km = switch (budget.group(2)) {
                    case "小时" -> amount * (walking ? 4.5 : 15);
                    case "分钟" -> amount * (walking ? 4.5 : 15) / 60;
                    default -> amount;
                };
                return recommend(matches.isEmpty() ? PLACES.get(0) : matches.get(0), km, walking, prompt);
            }
        }
        List<String> names = prompt.isEmpty() ? req.stops() : parse(prompt, lakePrompt);
        if (names == null || names.size() < 2 || names.size() > 10)
            throw new BusinessException("请给出起终点，可添加最多 8 个途经点");
        List<Place> stops = new ArrayList<>();
        Map<String, Place> known = new HashMap<>();
        String city = "";
        for (String name : names) {
            String text = name.trim();
            Place place = known.get(text);
            if (place == null) {
                if (COORDINATES.matcher(text).matches()) {
                    place = Place.parse(text, text.replace('，', ','));
                } else if (local || lakePrompt || (city.isEmpty() || city.startsWith("杭州")) &&
                        PLACES.stream().anyMatch(p -> p.name().equals(text))) {
                    place = landmark(text);
                    city = "杭州市";
                } else {
                    var results = maps.geocode(text, city);
                    if (results.isEmpty()) throw new BusinessException("天地图未找到「" + text + "」，请补充城市或详细地址");
                    var result = results.get(0);
                    place = Place.parse(text, String.valueOf(result.get("location")));
                    if (city.isBlank()) {
                        city = String.valueOf(result.getOrDefault("city", ""));
                        if (city.isBlank() && names.size() > 1) {
                            city = String.valueOf(maps.regeo(place.coordinates()).getOrDefault("city", ""));
                        }
                    }
                }
                known.put(text, place);
            }
            stops.add(place);
        }
        String title = req.title();
        if (title == null || title.isBlank()) {
            String end = names.get(names.size() - 1);
            String mode = walking ? "徒步" : "骑行";
            if (names.equals(LOOP)) title = "西湖环湖" + mode;
            else if (names.equals(HILLS)) title = "龙井山地" + mode;
            else title = names.get(0) + (names.get(0).equals(end) ? "环线" : " → " + end);
        }
        return routes.build(title.substring(0, Math.min(60, title.length())), req.provider(),
                walking ? "walking" : "riding", stops);
    }

    // Compare measured distances on the directed road graph, not straight-line estimates.
    private Roadbook recommend(Place start, double targetKm, boolean walking, String prompt) {
        if (targetKm < 2 || targetKm > 50) throw new BusinessException("离线推荐适用于约 2–50 公里的环线");
        boolean low = prompt.matches(".*(平路|少爬坡|轻松|休闲|少上坡).*");
        boolean hill = !low && prompt.matches(".*(爬坡|山地|挑战).*");
        Roadbook best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (List<String> tour : TOURS) {
            List<Place> points = new ArrayList<>(tour.stream().map(this::landmark).toList());
            // Insert the requested start by replacing the closest vertex of this loop.
            Place nearest = Collections.min(points, Comparator.comparingDouble(p ->
                    Math.hypot((p.lng() - start.lng()) * .864, p.lat() - start.lat())));
            Collections.rotate(points, -points.indexOf(nearest));
            points.set(0, start);
            points.add(start);
            if (prompt.contains("反向")) Collections.reverse(points);
            Roadbook current;
            try {
                current = routes.build(start.name() + (walking ? "徒步环线" : "骑行环线"),
                        "westlake", walking ? "walking" : "riding", points);
            } catch (BusinessException e) {
                // Two neighbouring landmarks may snap to the same road vertex.
                continue;
            }
            double delta = Math.abs(current.distanceMeters() - targetKm * 1000);
            double score = delta + current.ascentMeters() * (low ? 10 : hill ? -6 : 0);
            if (score < bestScore) {
                bestScore = score;
                best = current;
            }
        }
        if (best == null || Math.abs(best.distanceMeters() / 1000d - targetKm) > targetKm * .30)
            throw new BusinessException("该起点附近没有里程接近的推荐环线，请调整目标或手动选点");
        return best;
    }

    private Place landmark(String text) {
        String name = switch (text) {
            case "浙大玉泉" -> "浙江大学玉泉校区";
            case "虎跑动物园" -> "杭州动物园";
            default -> text;
        };
        return PLACES.stream().filter(p -> p.name().contains(name)).findFirst()
                .orElseThrow(() -> new BusinessException("西湖离线地点中没有「" + text + "」，请在地图选点或切换至天地图"));
    }

    // Bounded, deterministic shortcuts. Open-ended conversation stays in the optional model service.
    private List<String> parse(String prompt, boolean local) {
        String text = prompt.replaceAll("\\s+", "");
        List<String> names = new ArrayList<>();
        if (local) {
            var m = LANDMARK.matcher(text);
            while (m.find()) names.add(landmark(m.group()).name());
            if (names.size() < 2) {
                if (text.matches(".*(龙井|茶园|爬坡).*")) {
                    int start = names.isEmpty() ? 0 : HILLS.indexOf(names.get(0));
                    if (start < 0) return List.of(names.get(0), "龙井村", names.get(0));
                    names = new ArrayList<>(HILLS.subList(0, HILLS.size() - 1));
                    Collections.rotate(names, -start);
                    names.add(names.get(0));
                }
                else if (text.matches(".*(环西湖|环湖|西湖|绕湖).*")) {
                    int start = names.isEmpty() ? 0 : LOOP.indexOf(names.get(0));
                    if (start < 0) throw new BusinessException("请补充要经过的环湖地点");
                    names = new ArrayList<>(LOOP.subList(0, LOOP.size() - 1));
                    Collections.rotate(names, -start);
                    names.add(names.get(0));
                }
            }
        } else {
            String[] parts = text.replaceFirst("^.*?从", "").split("(?:出发|骑行|骑车|步行|骑|再)?(?:前往|经过|途经|经由|骑到|到|去|→|，|,|、|经)");
            for (String part : parts) {
                String name = part.replaceFirst("(出发|返回起点|回到起点|怎么走|[。？！?]).*$", "");
                if (!name.isBlank() && !name.equals("起点")) names.add(name);
            }
        }
        if (names.size() < 2) throw new BusinessException(local
                ? "请描述两个西湖周边地点，例如「从断桥经曲院风荷骑到雷峰塔」" : "请按「从北京天安门到北京颐和园」输入地点");
        if (text.matches(".*(回到起点|返回起点|回起点|往返|绕一圈).*") && !names.get(0).equals(names.get(names.size()-1)))
            names.add(names.get(0));
        if (text.contains("反向") || (local && names.equals(LOOP) && text.contains("顺时针") && !text.contains("逆时针")))
            Collections.reverse(names);
        return names;
    }
}
