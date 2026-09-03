package org.ridesketch.domain;

import java.util.List;

public record Segment(List<List<Double>> path, List<Double> elevations,
                      long distanceMeters, long durationSeconds, List<String> directions) {}
