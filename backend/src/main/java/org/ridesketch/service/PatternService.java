package org.ridesketch.service;

import org.ridesketch.common.BusinessException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 几何预览及可复用轮廓。道路匹配由 ShapeMatcher 单独完成。
 */
@Service
public class PatternService {

    private static final double DEFAULT_LNG = 116.397428;
    private static final double DEFAULT_LAT = 39.90923;
    private static final double METERS_PER_DEG_LAT = 111_320.0;
    private static final int SMOOTH_SAMPLES_PER_SEGMENT = 8;

    private record Template(String key, String name, String description,
                            double defaultDistanceKm, double[][] points, boolean smooth) {
    }

    private static final Map<String, Template> TEMPLATES = new LinkedHashMap<>();
    private static final Map<String, String> ALIASES = new LinkedHashMap<>();

    static {
        TEMPLATES.put("heart", new Template("heart", "心形", "经典心形轮廓，适合纪念日骑行",
                14, heartPoints(), false));
        TEMPLATES.put("circle", new Template("circle", "圆形", "等距环线，适合匀速拉练",
                18, circlePoints(), false));
        TEMPLATES.put("star", new Template("star", "五角星", "五角星轮廓，转角较急",
                18, densify(starPoints(), 12), false));
        TEMPLATES.put("rabbit", new Template("rabbit", "兔子", "兔子剪影（双耳 + 头部 + 身体 + 尾巴）",
                15, rabbitPoints(), true));

        TEMPLATES.put("dog", new Template("dog", "小狗", "竖耳、翘尾巴的小狗侧影",
                18, dogPoints(), false));

        ALIASES.put("小狗", "dog");
        ALIASES.put("狗狗", "dog");
        ALIASES.put("狗", "dog");
        ALIASES.put("小狗狗", "dog");
        ALIASES.put("心形", "heart");
        ALIASES.put("爱心", "heart");
        ALIASES.put("圆形", "circle");
        ALIASES.put("圆", "circle");
        ALIASES.put("五角星", "star");
        ALIASES.put("星形", "star");
        ALIASES.put("星星", "star");
        ALIASES.put("兔子", "rabbit");
        ALIASES.put("兔", "rabbit");
    }

    public List<Map<String, Object>> listTemplates() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Template t : TEMPLATES.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", t.key());
            m.put("name", t.name());
            m.put("description", t.description());
            m.put("defaultDistanceKm", t.defaultDistanceKm());
            list.add(m);
        }
        return list;
    }

    public Map<String, Object> generate(String pattern, String center, Double distanceKm, Double rotateDeg) {
        String key = resolveKey(pattern);
        Template template = TEMPLATES.get(key);
        double km = distanceKm == null ? template.defaultDistanceKm() : distanceKm;
        if (!Double.isFinite(km) || km < 1 || km > 60) throw new BusinessException("图案里程应在 1–60 公里之间");
        if (rotateDeg != null && (!Double.isFinite(rotateDeg) || Math.abs(rotateDeg) > 180)) {
            throw new BusinessException("旋转角度应在 -180° 到 180° 之间");
        }

        double[][] shape = template.smooth()
                ? catmullRom(template.points(), SMOOTH_SAMPLES_PER_SEGMENT)
                : template.points();
        if (rotateDeg != null && Math.abs(rotateDeg) > 0.0001) {
            shape = rotate(shape, rotateDeg);
        }

        double perimeterUnits = perimeter(shape);
        if (perimeterUnits <= 0) {
            throw new BusinessException("图案轮廓无效: " + key);
        }
        // 单位空间 → 米：按目标里程精确缩放
        double scaleMeters = km * 1000.0 / perimeterUnits;

        double[] c = parseCenter(center);
        double metersPerDegLng = METERS_PER_DEG_LAT * Math.cos(Math.toRadians(c[1]));

        double[][] meters = new double[shape.length][2];
        List<List<Double>> path = new ArrayList<>(shape.length + 1);
        for (int i = 0; i < shape.length; i++) {
            double mx = shape[i][0] * scaleMeters;
            double my = shape[i][1] * scaleMeters;
            meters[i][0] = mx;
            meters[i][1] = my;
            path.add(List.of(
                    round(c[0] + mx / metersPerDegLng, 6),
                    round(c[1] + my / METERS_PER_DEG_LAT, 6)));
        }
        path.add(path.get(0));

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("perimeterKm", round(perimeter(meters) / 1000.0, 2));
        stats.put("targetDistanceKm", round(km, 2));
        stats.put("bboxWidthKm", round(bboxWidth(meters) / 1000.0, 2));
        stats.put("bboxHeightKm", round(bboxHeight(meters) / 1000.0, 2));
        stats.put("areaKm2", round(Math.abs(signedArea(meters)) / 1_000_000.0, 2));
        stats.put("pointCount", path.size());
        stats.put("closed", true);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pattern", key);
        result.put("patternName", template.name());
        result.put("distanceKm", round(km, 2));
        result.put("center", List.of(c[0], c[1]));
        result.put("rotateDeg", rotateDeg == null ? 0 : rotateDeg);
        result.put("path", path);
        result.put("stats", stats);
        result.put("note", "几何预览，未贴合道路，请勿用于导航。");
        return result;
    }

    private String resolveKey(String pattern) {
        if (pattern == null || pattern.isBlank()) {
            return "heart";
        }
        String p = pattern.trim();
        if (TEMPLATES.containsKey(p.toLowerCase())) {
            return p.toLowerCase();
        }
        String alias = ALIASES.get(p);
        if (alias != null) {
            return alias;
        }
        throw new BusinessException("不支持的图案: " + pattern + "，可选: heart / circle / star / rabbit / dog");
    }

    // ---------- 模板轮廓（归一化坐标，X 向右，Y 向上） ----------

    record Outline(String name, double km, double[][] points) {}

    Outline outline(String pattern) {
        Template t = TEMPLATES.get(resolveKey(pattern));
        // At street scale extra interpolation points would bias the corner penalty.
        double[][] points = switch (t.key) {
            case "star" -> starPoints();
            case "circle", "heart" -> {
                double[][] sampled = new double[24][];
                for (int i=0; i<24; i++) sampled[i]=t.points[i*10];
                yield sampled;
            }
            default -> t.points;
        };
        return new Outline(t.name, t.defaultDistanceKm, points);
    }

    private static double[][] dogPoints() {
        double[][] points = {
                {0,10},{3,10},{3,12},{5,12},{5,14},{7.8,14},{7.8,8.5},
                {16,8.5},{16,10},{18,10},{18,12},{20,12},{20,7},{18.5,7},
                {18.5,0},{14,0},{14,1.6},{15.4,1.6},{15.4,3.8},{8.2,3.8},
                {8.2,0},{3.7,0},{3.7,1.6},{5,1.6},{5,6.8},{0,6.8}
        };
        for (double[] point : points) {
            point[0] -= 10;
            point[1] -= 7;
        }
        return points;
    }

    private static double[][] heartPoints() {
        int n = 240;
        double[][] pts = new double[n][2];
        for (int i = 0; i < n; i++) {
            double t = 2 * Math.PI * i / n;
            double x = 16 * Math.pow(Math.sin(t), 3);
            double y = 13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t);
            pts[i][0] = x / 16.0;
            pts[i][1] = y / 16.0;
        }
        return pts;
    }

    private static double[][] circlePoints() {
        int n = 240;
        double[][] pts = new double[n][2];
        for (int i = 0; i < n; i++) {
            double t = 2 * Math.PI * i / n;
            pts[i][0] = Math.cos(t);
            pts[i][1] = Math.sin(t);
        }
        return pts;
    }

    private static double[][] starPoints() {
        double[][] pts = new double[10][2];
        for (int i = 0; i < 10; i++) {
            double r = (i % 2 == 0) ? 1.0 : 0.45;
            double a = Math.PI / 2 + i * Math.PI / 5;
            pts[i][0] = Math.cos(a) * r;
            pts[i][1] = Math.sin(a) * r;
        }
        return pts;
    }

    /** 多边形边等距补点，便于地图 polyline 绘制与后续路网吸附。 */
    private static double[][] densify(double[][] pts, int perEdge) {
        int n = pts.length;
        double[][] out = new double[n * perEdge][2];
        int idx = 0;
        for (int i = 0; i < n; i++) {
            double[] a = pts[i];
            double[] b = pts[(i + 1) % n];
            for (int s = 0; s < perEdge; s++) {
                double t = (double) s / perEdge;
                out[idx][0] = a[0] + (b[0] - a[0]) * t;
                out[idx][1] = a[1] + (b[1] - a[1]) * t;
                idx++;
            }
        }
        return out;
    }

    /**
     * 兔子剪影轮廓控制点（约 36 个），经 Catmull-Rom 平滑后使用。
     * 顺序：尾巴 → 背部 → 左耳 → 耳间凹陷 → 右耳 → 头部/口鼻 → 前胸 → 前腿 → 腹部 → 后腿 → 臀部。
     */
    private static double[][] rabbitPoints() {
        return new double[][]{
                {-1.00, 0.02}, {-0.97, 0.16}, {-0.86, 0.22},
                {-0.62, 0.30}, {-0.36, 0.38},
                {-0.30, 0.50}, {-0.34, 0.78}, {-0.32, 0.96}, {-0.18, 1.00}, {-0.10, 0.82}, {-0.06, 0.52},
                {0.00, 0.46},
                {0.06, 0.62}, {0.10, 0.92}, {0.22, 1.00}, {0.30, 0.86}, {0.30, 0.60}, {0.36, 0.46},
                {0.52, 0.38}, {0.70, 0.28},
                {0.86, 0.20}, {0.92, 0.10}, {0.84, 0.02},
                {0.66, -0.06}, {0.52, -0.18},
                {0.58, -0.40}, {0.54, -0.62}, {0.40, -0.64}, {0.38, -0.40},
                {0.18, -0.44}, {-0.02, -0.46},
                {-0.24, -0.56}, {-0.42, -0.62}, {-0.54, -0.42},
                {-0.72, -0.28}, {-0.90, -0.16}
        };
    }

    // ---------- 几何工具 ----------

    /** 闭合 Catmull-Rom 平滑：每段采样 perSegment 个点。 */
    private static double[][] catmullRom(double[][] pts, int perSegment) {
        int n = pts.length;
        double[][] out = new double[n * perSegment][2];
        int idx = 0;
        for (int i = 0; i < n; i++) {
            double[] p0 = pts[(i - 1 + n) % n];
            double[] p1 = pts[i];
            double[] p2 = pts[(i + 1) % n];
            double[] p3 = pts[(i + 2) % n];
            for (int s = 0; s < perSegment; s++) {
                double t = (double) s / perSegment;
                double t2 = t * t;
                double t3 = t2 * t;
                out[idx][0] = 0.5 * ((2 * p1[0])
                        + (-p0[0] + p2[0]) * t
                        + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2
                        + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3);
                out[idx][1] = 0.5 * ((2 * p1[1])
                        + (-p0[1] + p2[1]) * t
                        + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2
                        + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3);
                idx++;
            }
        }
        return out;
    }

    private static double[][] rotate(double[][] pts, double deg) {
        double rad = Math.toRadians(deg);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double[][] out = new double[pts.length][2];
        for (int i = 0; i < pts.length; i++) {
            out[i][0] = pts[i][0] * cos - pts[i][1] * sin;
            out[i][1] = pts[i][0] * sin + pts[i][1] * cos;
        }
        return out;
    }

    private static double perimeter(double[][] closedPts) {
        double sum = 0;
        for (int i = 0; i < closedPts.length; i++) {
            double[] a = closedPts[i];
            double[] b = closedPts[(i + 1) % closedPts.length];
            sum += Math.hypot(b[0] - a[0], b[1] - a[1]);
        }
        return sum;
    }

    private static double signedArea(double[][] pts) {
        double sum = 0;
        for (int i = 0; i < pts.length; i++) {
            double[] a = pts[i];
            double[] b = pts[(i + 1) % pts.length];
            sum += a[0] * b[1] - b[0] * a[1];
        }
        return sum / 2.0;
    }

    private static double bboxWidth(double[][] pts) {
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (double[] p : pts) {
            min = Math.min(min, p[0]);
            max = Math.max(max, p[0]);
        }
        return max - min;
    }

    private static double bboxHeight(double[][] pts) {
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (double[] p : pts) {
            min = Math.min(min, p[1]);
            max = Math.max(max, p[1]);
        }
        return max - min;
    }

    private double[] parseCenter(String center) {
        if (center == null || center.isBlank()) return new double[]{DEFAULT_LNG, DEFAULT_LAT};
        var point = org.ridesketch.domain.Place.parse("中心点", center);
        if (Math.abs(point.lat()) > 85) throw new BusinessException("图案中心纬度超出范围");
        return new double[]{point.lng(), point.lat()};
    }

    private static double round(double v, int digits) {
        double p = Math.pow(10, digits);
        return Math.round(v * p) / p;
    }
}
