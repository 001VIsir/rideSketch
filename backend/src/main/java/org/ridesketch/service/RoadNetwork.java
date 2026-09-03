package org.ridesketch.service;

import org.ridesketch.common.BusinessException;
import org.ridesketch.domain.Place;
import org.ridesketch.domain.Segment;
import org.springframework.core.io.ClassPathResource;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Read-only directed graph. All search state belongs to a single request. */
final class RoadNetwork {
    static final int BIKE = 1, FOOT = 2, ACCESS_BARRIER = 4;
    record Node(double x, double y, double height, List<Edge> edges) {
        double distanceTo(double lng, double lat, double metersPerDegree) {
            return Math.hypot((x - lng) * metersPerDegree, (y - lat) * 111320);
        }
    }
    record Edge(int from, int to, int modes, double meters, double cost, String road) {}
    private record Visit(int node, double estimate, double cost) {}
    private final Node[] nodes;
    private final int[] modes;

    private final double scale;

    RoadNetwork(String filename, double metersPerDegree) throws IOException {
        scale = metersPerDegree;
        var resource = new ClassPathResource(filename);
        try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(resource.getInputStream())))) {
            nodes = new Node[in.readInt()];
            modes = new int[nodes.length];
            int count = in.readInt();
            for (int i = 0; i < nodes.length; i++) {
                nodes[i] = new Node(in.readInt() / 1e6, in.readInt() / 1e6, in.readShort() / 10d, new ArrayList<>());
            }
            String[] roads = new String[in.readInt()];
            for (int i = 0; i < roads.length; i++)
                roads[i] = new String(in.readNBytes(in.readUnsignedShort()), StandardCharsets.UTF_8);
            for (int i = 0; i < count; i++) {
                int a = in.readInt(), b = in.readInt(), flags = in.readUnsignedByte();
                double meters = nodes[a].distanceTo(nodes[b].x, nodes[b].y, scale);
                double cost = meters * in.readUnsignedByte() / 100d;
                String road = roads[in.readUnsignedShort()];
                nodes[a].edges.add(new Edge(a, b, flags, meters, cost, road));
                modes[a] |= flags;
            }
        }
    }

    private ShapeMatcher matcher;

    synchronized ShapeMatcher matcher() {
        if (matcher == null) matcher = new ShapeMatcher(nodes, scale);
        return matcher;
    }

    private int nearest(Place p, int mode) {
        int best = -1;
        double min = 500;
        for (int i = 0; i < nodes.length; i++) {
            if ((modes[i] & mode) == 0) continue;
            double d = nodes[i].distanceTo(p.lng(), p.lat(), scale);
            if (d < min) {
                min = d;
                best = i;
            }
        }
        if (best < 0) throw new BusinessException("「" + p.name() + "」附近 500 米没有可用的离线道路，请在附近道路重新选点");
        return best;
    }

    public Segment route(Place from, Place to, boolean walking) {
        int mode = walking ? FOOT : BIKE;
        int start = nearest(from, mode), end = nearest(to, mode);
        if (start == end) throw new BusinessException("「" + from.name() + "」和「" + to.name() + "」落在同一道路节点，请调整地点");
        return describe(search(start, end, mode), walking);
    }

    Segment describe(List<Edge> edges, boolean walking) {
        int end = edges.get(edges.size() - 1).to;
        List<List<Double>> path = new ArrayList<>();
        List<Double> elevations = new ArrayList<>();
        List<String> steps = new ArrayList<>();
        String road = "";
        double total = 0, section = 0;
        for (Edge e : edges) {
            Node node = nodes[e.from];
            path.add(List.of(node.x, node.y));
            elevations.add(node.height);
            if (!e.road.isBlank() && !e.road.equals(road)) {
                if (section > 0 && !road.isBlank()) {
                    steps.add(instruction(road, section));
                    section = 0;
                }
                road = e.road;
            }
            total += e.meters;
            section += e.meters;
        }
        steps.add(instruction(road, section));
        path.add(List.of(nodes[end].x, nodes[end].y));
        elevations.add(nodes[end].height);
        return new Segment(path, elevations, Math.round(total),
                Math.max(1, Math.round(total * 3.6 / (walking ? 4.5 : 15))), steps);
    }

    private static String instruction(String name, double meters) {
        return (name.isBlank() ? "沿途道路" : name) + " · " + Math.round(meters) + " 米";
    }

    // A*: the cost multiplier on every edge is >= 1, so straight-line distance
    // is an admissible lower bound in the same local metre projection.
    private List<Edge> search(int start, int end, int mode) {
        var queue = new PriorityQueue<>(Comparator.comparingDouble(Visit::estimate));
        Edge[] prev = new Edge[nodes.length];
        double[] scores = new double[nodes.length];
        Arrays.fill(scores, Double.POSITIVE_INFINITY);
        scores[start] = 0;
        queue.add(new Visit(start, 0, 0));
        while (!queue.isEmpty()) {
            Visit current = queue.poll();
            if (current.cost > scores[current.node]) continue;
            if (current.node == end) {
                List<Edge> edges = new ArrayList<>();
                for (int i = end; i != start; i = prev[i].from) edges.add(prev[i]);
                Collections.reverse(edges);
                return edges;
            }
            for (Edge e : nodes[current.node].edges) {
                double next = current.cost + e.cost;
                if ((e.modes & mode) == 0 || next >= scores[e.to]) continue;
                scores[e.to] = next;
                prev[e.to] = e;
                double remaining = nodes[e.to].distanceTo(nodes[end].x, nodes[end].y, scale);
                queue.add(new Visit(e.to, next + remaining, next));
            }
        }
        throw new BusinessException("未找到连通的道路，请调整途经点");
    }
}
