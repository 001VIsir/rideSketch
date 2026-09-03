package org.ridesketch.service;

import org.ridesketch.common.BusinessException;
import org.ridesketch.domain.Place;
import org.ridesketch.domain.Segment;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class OfflineRouter {
    private record Region(String name, String file, double west, double south, double east, double north, double scale) {
        boolean contains(Place p) {
            return p.lng() >= west && p.lng() <= east && p.lat() >= south && p.lat() <= north;
        }

        RoadNetwork load() {
            try {
                return new RoadNetwork(file + ".bin.gz", scale);
            } catch (IOException e) {
                throw new BusinessException(name + "路网数据读取失败，请检查安装包");
            }
        }
    }

    private static final Region LAKE = new Region("西湖", "westlake", 120.08, 30.19, 120.21, 30.305, 96300);
    private static final List<Region> REGIONS = List.of(LAKE,
            new Region("北京", "beijing", 116.23, 39.85, 116.49, 40.055, 85300),
            new Region("上海", "shanghai", 121.34, 31.14, 121.59, 31.33, 95200),
            new Region("南宁", "nanning", 108.19, 22.71, 108.50, 22.93, 102600));

    // Only materialize an area's graph when the first request needs it.
    private final Map<Region, RoadNetwork> graphs = new ConcurrentHashMap<>();

    boolean westLake(Place p) {
        return LAKE.contains(p);
    }

    public boolean covers(List<Place> places) {
        return !places.isEmpty() && REGIONS.stream().anyMatch(region -> places.stream().allMatch(region::contains));
    }

    public Segment route(Place from, Place to, boolean walking) {
        for (Region region : REGIONS) {
            if (region.contains(from) && region.contains(to))
                return graphs.computeIfAbsent(region, Region::load).route(from, to, walking);
        }
        throw new BusinessException("起终点不在同一片内置路网内");
    }

    RoadNetwork network(String city) {
        for (Region region : REGIONS) {
            if (region.name.equals(city)) return graphs.computeIfAbsent(region, Region::load);
        }
        throw new BusinessException("请选择北京、杭州、上海或南宁");
    }
}
