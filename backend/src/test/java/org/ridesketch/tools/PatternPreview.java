package org.ridesketch.tools;

import org.ridesketch.service.PatternService;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 图案路线效果图生成器（Phase 1 验证用，无第三方依赖）。
 *
 * <p>直接调用真实的 {@link PatternService}，把 4 种图案渲染成一张 PNG 预览图，
 * 用于在不启动服务的情况下快速验证图案形状与质量指标。
 *
 * <p>用法：
 * <pre>
 *   javac -d target/preview -cp target/classes src/test/java/org/ridesketch/tools/PatternPreview.java
 *   java -Djava.awt.headless=true -cp "target/classes;target/preview" org.ridesketch.tools.PatternPreview docs/preview 20
 * </pre>
 */
public class PatternPreview {

    private static final int CELL = 520;
    private static final int PAD = 46;

    public static void main(String[] args) throws Exception {
        String outDir = args.length > 0 ? args[0] : "docs/preview";
        double distanceKm = args.length > 1 ? Double.parseDouble(args[1]) : 20;
        new File(outDir).mkdirs();

        PatternService service = new PatternService();
        String[][] items = {
                {"rabbit", "Rabbit"},
                {"heart", "Heart"},
                {"star", "Star"},
                {"circle", "Circle"}
        };

        BufferedImage image = new BufferedImage(CELL * 2, CELL * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));

        System.out.printf("%-8s %-10s %-10s %-14s %-10s %s%n",
                "pattern", "周长(km)", "目标(km)", "包围盒(km)", "面积(km²)", "点数");

        for (int i = 0; i < items.length; i++) {
            String key = items[i][0];
            String label = items[i][1];
            Map<String, Object> result = service.generate(key, null, distanceKm, 0.0);

            @SuppressWarnings("unchecked")
            List<List<Double>> path = (List<List<Double>>) result.get("path");
            @SuppressWarnings("unchecked")
            Map<String, Object> stats = (Map<String, Object>) result.get("stats");

            int ox = (i % 2) * CELL;
            int oy = (i / 2) * CELL;
            drawPanel(g, ox, oy, label, path, stats);
            printAscii(key, path);

            System.out.printf("%-8s %-10s %-10s %-14s %-10s %s%n",
                    key,
                    stats.get("perimeterKm"),
                    stats.get("targetDistanceKm"),
                    stats.get("bboxWidthKm") + "x" + stats.get("bboxHeightKm"),
                    stats.get("areaKm2"),
                    stats.get("pointCount"));
        }

        File out = new File(outDir, "pattern-preview.png");
        ImageIO.write(image, "png", out);
        System.out.println("预览图已生成: " + out.getAbsolutePath());
    }

    /** 控制台 ASCII 预览：便于在无图形环境下核验形状。 */
    private static void printAscii(String label, List<List<Double>> path) {
        int width = 74;
        int height = 30;
        char[][] grid = new char[height][width];
        for (char[] row : grid) {
            Arrays.fill(row, ' ');
        }
        double minLng = Double.MAX_VALUE;
        double maxLng = -Double.MAX_VALUE;
        double minLat = Double.MAX_VALUE;
        double maxLat = -Double.MAX_VALUE;
        for (List<Double> p : path) {
            minLng = Math.min(minLng, p.get(0));
            maxLng = Math.max(maxLng, p.get(0));
            minLat = Math.min(minLat, p.get(1));
            maxLat = Math.max(maxLat, p.get(1));
        }
        double spanLng = Math.max(1e-9, maxLng - minLng);
        double spanLat = Math.max(1e-9, maxLat - minLat);
        // 字符单元高宽比约 2:1，垂直方向按 2 倍折算，保持形状比例
        double s = Math.min((width - 1) / spanLng, (height - 1) * 2.0 / spanLat);
        double offsetX = ((width - 1) - spanLng * s) / 2;
        double offsetY = ((height - 1) - spanLat * s / 2.0) / 2;
        for (List<Double> p : path) {
            int gx = (int) Math.round((p.get(0) - minLng) * s + offsetX);
            int gy = (int) Math.round((maxLat - p.get(1)) * s / 2.0 + offsetY);
            if (gy >= 0 && gy < height && gx >= 0 && gx < width) {
                grid[gy][gx] = '#';
            }
        }
        System.out.println();
        System.out.println("===== ASCII: " + label + " =====");
        for (char[] row : grid) {
            System.out.println(new String(row).replaceAll("\\s+$", ""));
        }
    }

    private static void drawPanel(Graphics2D g, int ox, int oy, String label,
                                  List<List<Double>> path, Map<String, Object> stats) {
        double minLng = Double.MAX_VALUE;
        double maxLng = -Double.MAX_VALUE;
        double minLat = Double.MAX_VALUE;
        double maxLat = -Double.MAX_VALUE;
        for (List<Double> p : path) {
            minLng = Math.min(minLng, p.get(0));
            maxLng = Math.max(maxLng, p.get(0));
            minLat = Math.min(minLat, p.get(1));
            maxLat = Math.max(maxLat, p.get(1));
        }

        g.setColor(new Color(0xE8EDF5));
        g.fillRoundRect(ox + 14, oy + 14, CELL - 28, CELL - 28, 12, 12);
        g.setColor(new Color(0xC7D2E4));
        g.drawRoundRect(ox + 14, oy + 14, CELL - 28, CELL - 28, 12, 12);

        double spanLng = Math.max(1e-9, maxLng - minLng);
        double spanLat = Math.max(1e-9, maxLat - minLat);
        double usable = CELL - 2.0 * PAD;
        double s = Math.min(usable / spanLng, usable / spanLat);
        double offsetX = ox + PAD + (usable - spanLng * s) / 2;
        double offsetY = oy + PAD + (usable - spanLat * s) / 2;

        int n = path.size();
        int[] xs = new int[n];
        int[] ys = new int[n];
        for (int k = 0; k < n; k++) {
            xs[k] = (int) Math.round(offsetX + (path.get(k).get(0) - minLng) * s);
            ys[k] = (int) Math.round(offsetY + (maxLat - path.get(k).get(1)) * s);
        }

        g.setColor(new Color(0x1D2B4D));
        g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawPolyline(xs, ys, n);

        g.setColor(new Color(0x67C23A));
        g.fillOval(xs[0] - 7, ys[0] - 7, 14, 14);
        g.setColor(Color.WHITE);
        g.fillOval(xs[0] - 3, ys[0] - 3, 6, 6);

        g.setColor(new Color(0x1D2B4D));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        g.drawString(label, ox + 26, oy + 40);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        g.setColor(new Color(0x5A6B87));
        String line1 = "perimeter " + stats.get("perimeterKm") + " km";
        String line2 = "bbox " + stats.get("bboxWidthKm") + " x " + stats.get("bboxHeightKm")
                + " km  |  area " + stats.get("areaKm2") + " km2";
        String line3 = "points " + stats.get("pointCount") + "  (closed loop)";
        g.drawString(line1, ox + 26, oy + CELL - 58);
        g.drawString(line2, ox + 26, oy + CELL - 40);
        g.drawString(line3, ox + 26, oy + CELL - 22);
    }
}
