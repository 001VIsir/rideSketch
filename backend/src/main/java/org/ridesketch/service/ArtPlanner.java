package org.ridesketch.service;

import lombok.RequiredArgsConstructor;
import org.ridesketch.common.BusinessException;
import org.ridesketch.domain.*;
import org.ridesketch.dto.ArtRequest;
import org.ridesketch.infrastructure.OutlineClient;
import org.springframework.stereotype.Service;

import java.awt.geom.Line2D;
import java.util.*;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class ArtPlanner {
    private final PatternService patterns;
    private final OfflineRouter offline;
    private final OutlineClient ai;
    private static final Pattern KM = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(公里|千米|km)", Pattern.CASE_INSENSITIVE);
    private static final String AREAS = "图案路线目前覆盖北京、杭州、上海和南宁的部分城区";
    private static final Pattern CITY = Pattern.compile("北京|上海|南宁|杭州|西湖");
    private static final Map<String,String> LOCAL = Map.of(
            "狗狗|小狗|小犬|狗子|狗形|狗的图案", "dog", "爱心|心形|桃心", "heart",
            "圆圈|圆形", "circle", "五角星|星星|星形", "star", "兔子|小兔", "rabbit");

    static boolean accepts(String text) {
        return text.matches("(?s).*(图案|形状|轮廓|剪影|轨迹画|画一|骑出|骑[一两]?[个只条颗]|爱心|心形|五角星|兔子|小狗|狗狗).*")
                && !text.matches(".*骑一?个(半?小时|钟头|圈|来回|往返|环线).*");
    }

    public Roadbook plan(ArtRequest request) {
        String prompt = Objects.toString(request.description(), "").strip();
        String city = "杭州".equals(request.city()) ? "西湖" : request.city();
        String key = request.pattern();
        String source = "本地轮廓";
        Double km = request.distanceKm();
        boolean mirror = false;
        PatternService.Outline outline = null;
        if (!prompt.isEmpty()) {
            if (prompt.matches(".*(出发|起点|必经|途经).*"))
                throw new BusinessException("图案路线在区域内自动选起点，暂不支持指定起点和途经点");
            var distance = KM.matcher(prompt);
            if (distance.find()) {
                km = Double.parseDouble(distance.group(1));
                if (!Double.isFinite(km) || km<5 || km>36) throw new BusinessException("路网图案支持 5–36 公里");
            }
            var cities = CITY.matcher(prompt).results()
                    .map(m -> m.group().equals("杭州") ? "西湖" : m.group()).distinct().toList();
            if (cities.size() > 1) throw new BusinessException("图案环线每次只能选择一个城市");
            if (!cities.isEmpty()) city = cities.get(0);
            OutlineClient.Design design = null;
            try {
                design = ai.design(prompt);
            } catch (BusinessException unavailable) {
                // Never silently replace an unknown subject with a default pattern.
                if (cities.isEmpty() && prompt.matches(".*(广州|深圳|重庆|成都|南京|天津|武汉|西安|苏州|厦门|长沙|青岛|济南|郑州|昆明|在.{2,6}骑).*"))
                    throw new BusinessException(AREAS);
                var local = LOCAL.entrySet().stream().filter(e -> prompt.matches(".*("+e.getKey()+").*")).toList();
                if (local.size()!=1 || prompt.matches(".*(趴|坐|奔跑|跳跃|正脸|头像|品种).*")) throw unavailable;
                key = local.get(0).getValue();
                mirror = prompt.contains("朝右");
                if (ai.enabled()) source = "AI 不可用，已用本地轮廓";
            }
            if (design != null) {
                if (cities.isEmpty()) {
                    if ("其他".equals(design.city())) throw new BusinessException(AREAS);
                    if (design.city() != null && CITY.matcher(design.city()).matches())
                        city = "杭州".equals(design.city()) ? "西湖" : design.city();
                }
                if (km == null) km = design.km();
                key = design.shape();
                mirror = design.mirror();
                if ("custom".equals(key)) {
                    outline = custom(design);
                    source = "DeepSeek 绘制";
                } else source = "DeepSeek 选形";
            }
        }
        if (outline == null) {
            if (key == null || key.isBlank()) throw new BusinessException("请输入图案描述或选择轮廓");
            outline = patterns.outline(key);
        }
        if (km == null) km = outline.km();
        double rotation = request.rotateDeg() == null ? 0 : request.rotateDeg();
        if (!Double.isFinite(km) || km<5 || km>36 || !Double.isFinite(rotation) || Math.abs(rotation)>180)
            throw new BusinessException("路网图案支持 5–36 公里，旋转角度范围为 ±180°");
        RoadNetwork net = offline.network(city);
        double[][] points = outline.points();
        if (mirror) points = Arrays.stream(points).map(p -> new double[]{-p[0],p[1]}).toArray(double[][]::new);
        var art = new Roadbook.Art(outline.name(), source, km,
                Arrays.stream(points).map(p -> List.of(p[0],p[1])).toList());
        var match = net.matcher().find(points, km*1000, rotation);
        return book(net, match.edges(), city, art);
    }

    private static PatternService.Outline custom(OutlineClient.Design design) {
        String name = design.name();
        double[][] p = design.points();
        var invalid = new BusinessException("AI 轮廓过于复杂或有交叉，请换一种简洁的描述");
        if (name == null || !name.matches("[\\p{IsHan}a-zA-Z0-9 ]{1,16}") ||
                p == null || p.length<3 || p.length>33) throw invalid;
        for (double[] point : p)
            if (point==null || point.length!=2 || !inRange(point[0]) || !inRange(point[1])) throw invalid;
        if (Arrays.equals(p[0],p[p.length-1])) p = Arrays.copyOf(p,p.length-1);
        if (p.length<3 || p.length>32) throw invalid;
        double area=0;
        for (int i=0;i<p.length;i++) {
            double[] a=p[i], b=p[(i+1)%p.length];
            if (Arrays.equals(a,b)) throw invalid;
            area+=a[0]*b[1]-b[0]*a[1];
            for (int j=i+2; j<p.length; j++) {
                if (i==0 && j==p.length-1) continue;
                double[] c=p[j], d=p[(j+1)%p.length];
                if (Line2D.linesIntersect(a[0],a[1],b[0],b[1],c[0],c[1],d[0],d[1])) throw invalid;
            }
        }
        if (Math.abs(area)<100) throw invalid;
        return new PatternService.Outline(name,18,p);
    }

    private static boolean inRange(double value) {
        return Double.isFinite(value) && value>=0 && value<=100;
    }

    // Split the fitted loop near named roads. Re-routing the stops would lose the silhouette.
    private Roadbook book(RoadNetwork net, List<RoadNetwork.Edge> edges, String city, Roadbook.Art art) {
        List<Place> stops = new ArrayList<>();
        List<Segment> segments = new ArrayList<>();
        int n = edges.size();
        double total = edges.stream().mapToDouble(RoadNetwork.Edge::meters).sum();
        double distance = 0;
        int start = 0;
        for (int i=1; i<=n; i++) {
            var current=edges.get(i-1);
            distance += current.meters();
            if (i<n && (segments.size()>=4 || distance<total*(segments.size()+1)/5 ||
                    (current.road().isBlank() && distance<total*(segments.size()+1.3)/5))) continue;
            var section = edges.subList(start,i);
            var segment = net.describe(section,false);
            segments.add(segment);
            var p = segment.path().get(0);
            String name = section.stream().map(RoadNetwork.Edge::road).filter(s -> !s.isBlank()).findFirst()
                    .orElse("路段 " + segments.size());
            stops.add(new Place(name,p.get(0),p.get(1)));
            start=i;
        }
        stops.add(stops.get(0));
        String label = "西湖".equals(city) ? "杭州" : city;
        return RouteService.assemble(label+" · "+art.name()+"环线", "西湖".equals(city)?"westlake":"tianditu",
                "riding", stops, segments, true, art);
    }
}
