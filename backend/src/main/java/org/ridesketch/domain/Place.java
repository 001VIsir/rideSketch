package org.ridesketch.domain;

import org.ridesketch.common.BusinessException;

public record Place(String name, double lng, double lat) {
    public Place {
        if (name == null || name.isBlank() || name.length() > 100)
            throw new BusinessException("地点名称应为 1–100 个字");
        if (!Double.isFinite(lng) || !Double.isFinite(lat) || Math.abs(lng) > 180 || Math.abs(lat) > 90)
            throw new BusinessException("经纬度超出范围");
    }

    public String coordinates() {
        return lng + "," + lat;
    }

    public static Place parse(String name, String coordinates) {
        String[] p = coordinates == null ? new String[0] : coordinates.split(",", -1);
        if (p.length == 2) {
            try {
                return new Place(name, Double.parseDouble(p[0]), Double.parseDouble(p[1]));
            } catch (NumberFormatException ignored) {
                // Normalize invalid numeric input to the same API error as an incomplete pair.
            }
        }
        throw new BusinessException("坐标应为 经度,纬度");
    }
}
