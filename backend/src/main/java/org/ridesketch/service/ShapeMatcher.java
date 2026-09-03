package org.ridesketch.service;

import org.ridesketch.common.BusinessException;
import org.ridesketch.service.RoadNetwork.Edge;
import org.ridesketch.service.RoadNetwork.Node;

import java.util.*;

/** Fit a closed, planar outline to the directed bicycle graph. All lengths are in metres. */
final class ShapeMatcher {
    private static final int CELL = 20;
    private final Node[] nodes;
    private final double[] x, y;
    private final int width, height;
    private final int[] field;
    private final int[] nearest;

    ShapeMatcher(Node[] nodes, double longitudeScale) {
        this.nodes = nodes;
        double west = Arrays.stream(nodes).mapToDouble(Node::x).min().orElseThrow();
        double south = Arrays.stream(nodes).mapToDouble(Node::y).min().orElseThrow();
        x = Arrays.stream(nodes).mapToDouble(n -> (n.x() - west) * longitudeScale).toArray();
        y = Arrays.stream(nodes).mapToDouble(n -> (n.y() - south) * 111320).toArray();
        width = 2 + (int)(Arrays.stream(x).max().orElseThrow() / CELL);
        height = 2 + (int)(Arrays.stream(y).max().orElseThrow() / CELL);
        field = new int[width * height];
        nearest = new int[field.length];
        Arrays.fill(field, 500);
        for (Node n : nodes) for (Edge e : n.edges()) {
            if (!eligible(e)) continue;
            int steps = 1 + (int)(e.meters() / CELL);
            int penalty = (int)(quality(e) * 65);
            for (int i = 0; i <= steps; i++) {
                double t = (double)i / steps;
                int idx = cell(x[e.from()] * (1-t) + x[e.to()] * t, y[e.from()] * (1-t) + y[e.to()] * t);
                if (penalty >= field[idx]) continue;
                field[idx] = penalty;
                nearest[idx] = t < .5 ? e.from() : e.to();
            }
        }
        // Two chamfer passes approximate distance to a usable street before costly graph searches.
        for (int i=0; i<field.length; i++) propagate(i, 1);
        for (int i=field.length-1; i>=0; i--) propagate(i, -1);
    }

    private void propagate(int i, int direction) {
        int column = i % width;
        boolean previous = column-direction >= 0 && column-direction < width;
        if (previous) relax(i, i-direction, CELL);
        int adjacent = i-direction*width;
        if (adjacent < 0 || adjacent >= field.length) return;
        relax(i, adjacent, CELL);
        if (previous) relax(i, adjacent-direction, 28);
        if (column+direction >= 0 && column+direction < width) relax(i, adjacent+direction, 28);
    }

    // Keep automatic leisure loops away from the tightly controlled central precinct.
    private boolean eligible(Edge e) {
        Node n = nodes[e.to()];
        return (e.modes() & (RoadNetwork.BIKE | RoadNetwork.ACCESS_BARRIER)) == RoadNetwork.BIKE
                && !(n.x() > 116.372 && n.x() < 116.405
                && n.y() > 39.897 && n.y() < 39.926);
    }

    private static double quality(Edge e) {
        return (e.road().isBlank() ? .78 : 0) + (e.cost() > e.meters()*1.3 ? .27 : 0);
    }
    private int cell(double a, double b) {
        return (int)Math.round(a / CELL) + width * (int)Math.round(b / CELL);
    }
    private void relax(int i, int j, int distance) {
        if (field[i] > field[j] + distance) {
            field[i] = field[j] + distance;
            nearest[i] = nearest[j];
        }
    }

    private record Point(double x, double y) {
        double distance(Point b) { return Math.hypot(x-b.x, y-b.y); }
        Point interpolate(Point b, double t) { return new Point(x+t*(b.x-x), y+t*(b.y-y)); }
    }
    private record Placement(double score, int cx, int cy, double scale, double angle) {
        Point project(Point p) {
            double a = Math.cos(angle)*scale, b = Math.sin(angle)*scale;
            return new Point(cx*CELL + a*p.x - b*p.y, cy*CELL + b*p.x + a*p.y);
        }
    }
    record Match(double score, List<Edge> edges) {}

    synchronized Match find(double[][] shape, double meters, double rotation) {
        Point[] outline = normalize(shape);
        Search search = new Search(meters);
        Match best = matchAt(outline, meters, rotation, search, null);
        // A slightly different heading can align a silhouette with the local street grid.
        // The default heading can follow the grid. Charge a small penalty for extra
        // rotation so a marginal improvement does not needlessly tilt the outline.
        if (rotation == 0) {
            Match tilted = matchAt(outline, meters, -9, search, null);
            tilted = matchAt(outline, meters, 9, search, tilted);
            if (tilted != null && (best == null || best.score > 1.6 || tilted.score + .06 < best.score))
                best = tilted;
        }
        if (best == null || best.score > 1.6)
            throw new BusinessException("没有找到轮廓足够接近的骑行环线，请增加里程或简化图案");
        return best;
    }

    private Match matchAt(Point[] outline, double meters, double rotation, Search search, Match best) {
        for (Placement placement : shortlist(outline, meters, rotation)) {
            Point[] target = Arrays.stream(outline).map(placement::project).toArray(Point[]::new);
            for (int dir : new int[]{1, -1}) {
                Match candidate = search.fit(target, dir);
                if (candidate != null && (best == null || candidate.score < best.score)) best = candidate;
            }
        }
        return best;
    }

    // Unit perimeter, origin at the bounding box centre. Put the seam in a long straight.
    private static Point[] normalize(double[][] shape) {
        Point[] points = Arrays.stream(shape).map(p -> new Point(p[0], p[1])).toArray(Point[]::new);
        double length = 0, longest = 0;
        int seam = 0;
        var xs = Arrays.stream(points).mapToDouble(Point::x).summaryStatistics();
        var ys = Arrays.stream(points).mapToDouble(Point::y).summaryStatistics();
        for (int i = 0; i < points.length; i++) {
            double d = points[i].distance(points[(i+1)%points.length]);
            length += d;
            if (d > longest) { longest = d; seam = i; }
        }
        if (!Double.isFinite(length) || length < .001) throw new BusinessException("轮廓无效，请换个描述");
        Point[] result = new Point[points.length+1];
        for (int i = 1; i < result.length; i++) {
            Point p = points[(seam+i)%points.length];
            result[i] = new Point((p.x-(xs.getMin()+xs.getMax())/2)/length, (p.y-(ys.getMin()+ys.getMax())/2)/length);
        }
        result[0] = result[1].interpolate(result[points.length], .5);
        return result;
    }

    private List<Placement> shortlist(Point[] outline, double meters, double rotation) {
        List<Point> probes = new ArrayList<>();
        for (int i=0; i<outline.length; i++) {
            Point a = outline[i], b = outline[(i+1)%outline.length];
            int count = (int)Math.ceil(a.distance(b)*85);
            for (int j=0; j<count; j++) probes.add(a.interpolate(b, (double)j/count));
        }
        // Keep geographically distinct candidates to avoid spending all attempts in one block.
        Placement[] cells = new Placement[(width/30+1)*(height/30+1)];
        for (double factor : new double[]{.77,.82,.87,.92,.97,1.02,1.07}) {
            for (int offset : new int[]{-5,-2,1,4}) {
                var t = new Placement(0,0,0,meters*factor,Math.toRadians(rotation+offset));
                int[] shifts = new int[probes.size()];
                int left=2, right=width-2, bottom=2, top=height-2;
                for (int i=0;i<shifts.length;i++) {
                    Point p = t.project(probes.get(i));
                    int dx = (int)Math.round(p.x/CELL), dy = (int)Math.round(p.y/CELL);
                    shifts[i] = dx + dy*width;
                    left = Math.max(left,2-dx);
                    right = Math.min(right,width-2-dx);
                    bottom = Math.max(bottom,2-dy);
                    top = Math.min(top,height-2-dy);
                }
                for (int row=bottom; row<top; row+=5) for (int col=left; col<right; col+=5) {
                    int sum=0, start=col+row*width;
                    for (int shift : shifts) {
                        int d = Math.min(250, field[start+shift]);
                        sum += d*d;
                    }
                    int idx = row/30 * (width/30+1) + col/30;
                    double score = sum / (double)shifts.length + 12000*(factor-.94)*(factor-.94);
                    if (cells[idx] == null || cells[idx].score > score)
                        cells[idx] = new Placement(score,col,row,t.scale,t.angle);
                }
            }
        }
        return Arrays.stream(cells).filter(Objects::nonNull).sorted(Comparator.comparingDouble(Placement::score))
                .limit(190).toList();
    }
    private record Trace(int node, double cost, Trace previous, Edge edge) {}

    /** Multi-source Dijkstra per outline segment. Carry several possible corner vertices
     * into the next stage so that a one-way street or an offset junction needn't break the loop. */
    private final class Search {
        private final Trace[] best = new Trace[nodes.length];
        private final int[] touched = new int[nodes.length];
        private int count;
        private final PriorityQueue<Trace> open = new PriorityQueue<>(Comparator.comparingDouble(Trace::cost));
        private final double meters, unit, radius;
        Search(double meters) {
            this.meters = meters;
            unit = Math.max(95, meters/85);
            radius = unit * 1.65;
        }
        void offer(Trace item) {
            if (best[item.node] == null) touched[count++] = item.node;
            best[item.node] = item;
            open.add(item);
        }
        void clear() {
            open.clear();
            while (count > 0) best[touched[--count]] = null;
        }
        Match fit(Point[] points, int dir) {
            int n = points.length;
            int first = cell(points[0].x, points[0].y);
            if (field[first] >= 500) return null;
            int start = nearest[first];
            List<Trace> seeds = List.of(new Trace(start,0,null,null));
            for (int i=0; i<n; i++) {
                Point a = points[(n+i*dir)%n], b = points[(n+(i+1)*dir)%n];
                clear();
                for (Trace seed : seeds) offer(seed);
                double dx=b.x-a.x, dy=b.y-a.y, len2=dx*dx+dy*dy;
                double limit=seeds.get(0).cost+10*(unit+Math.sqrt(len2));
                while (!open.isEmpty()) {
                    Trace current=open.poll();
                    int v=current.node;
                    if (best[v]!=current) continue;
                    if (i==n-1 && v==start) break;
                    for (Edge e : nodes[v].edges()) {
                        if (!eligible(e) || e.meters()<.01) continue;
                        int w=e.to();
                        if (best[w]!=null && best[w].cost<=current.cost) continue;
                        double rx=x[w]-a.x, ry=y[w]-a.y;
                        double t=len2==0 ? 0 : Math.min(1,Math.max(0,(rx*dx+ry*dy)/len2));
                        double offset=sq(rx-t*dx)+sq(ry-t*dy);
                        if (offset>radius*radius) continue;
                        double cost=current.cost+e.meters()*(.36+offset/(unit*unit)+quality(e));
                        if (cost>limit || (best[w]!=null && best[w].cost<=cost)) continue;
                        offer(new Trace(w,cost,current,e));
                    }
                }
                if (i==n-1) return finish(best[start]);
                seeds=new ArrayList<>();
                for (int k=0;k<count;k++) {
                    int v=touched[k];
                    double d2=sq(x[v]-b.x)+sq(y[v]-b.y);
                    if (d2>sq(radius*.83)) continue;
                    Trace trace=best[v];
                    seeds.add(new Trace(v,trace.cost+1.45*d2/unit,trace.previous,trace.edge));
                }
                if (seeds.isEmpty()) return null;
                seeds.sort(Comparator.comparingDouble(Trace::cost));
                if (seeds.size()>22) seeds=seeds.subList(0,22);
            }
            return null;
        }

        private Match finish(Trace last) {
            if (last==null) return null;
            var edges=new ArrayList<Edge>();
            double length=0, repeated=0;
            Set<Integer> seen=new HashSet<>();
            for (Trace t=last;t.edge!=null;t=t.previous) {
                Edge e=t.edge;
                length+=e.meters();
                if (!seen.add(e.from())) repeated+=e.meters();
                edges.add(e);
            }
            // Erase short dead-end excursions. The remaining edges are still connected.
            if (repeated > 0) {
                var clean = new ArrayList<Edge>();
                Map<Integer,Integer> pos = new HashMap<>();
                for (Edge e : edges) {
                    int idx = pos.getOrDefault(e.to(), clean.size());
                    while (clean.size() > idx) {
                        Edge removed = clean.remove(clean.size()-1);
                        length -= removed.meters();
                        pos.remove(removed.to());
                    }
                    pos.put(e.to(), clean.size());
                    clean.add(e);
                }
                edges = clean;
            }
            double deviation=Math.abs(length/meters-1);
            if (deviation>.21 || repeated>length*.05) return null;
            Collections.reverse(edges);
            double score=last.cost/length + deviation*1.6 + repeated/length*8;
            return new Match(score,edges);
        }
    }

    private static double sq(double v) { return v*v; }
}
