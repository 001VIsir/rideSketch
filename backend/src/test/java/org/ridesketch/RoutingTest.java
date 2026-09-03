package org.ridesketch;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.ridesketch.common.BusinessException;
import org.ridesketch.domain.*;
import org.ridesketch.dto.BookRequest;
import org.ridesketch.dto.ArtRequest;
import org.ridesketch.infrastructure.OutlineClient;
import org.ridesketch.service.*;

import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class RoutingTest {
    private static OfflineRouter offline;
    private static BookPlanner planner;

    @BeforeAll
    static void loadGraph() throws Exception {
        offline = new OfflineRouter();
        planner = new BookPlanner(new RouteService(null, offline), null, null);
    }

    @Test
    void freeformUsesTheGeneratedOutlineAndRejectsIntersections() {
        var ai = mock(OutlineClient.class);
        var planner = new ArtPlanner(new PatternService(),offline,ai);
        var req = new ArtRequest("西湖",null,"北京小鲸鱼图案",null,null);
        double[][] points = {{2,44},{8,60},{28,70},{55,70},{75,61},{82,54},{97,76},
                {87,46},{97,20},{82,36},{72,30},{48,23},{20,26},{6,34}};
        when(ai.design(req.description())).thenReturn(
                new OutlineClient.Design("小鲸鱼","北京",20d,"custom",points,false,null),
                new OutlineClient.Design("交叉","北京",18d,"custom",
                        new double[][]{{0,0},{80,70},{90,0},{0,95}},false,null));
        var result = planner.plan(req);
        assertThat(result.title()).contains("北京","小鲸鱼");
        assertThat(result.art().source()).isEqualTo("DeepSeek 绘制");
        assertThat(result.art().outline()).hasSize(points.length);
        assertThat(result.path().get(0)).isEqualTo(result.path().get(result.path().size()-1));
        assertThatThrownBy(() -> planner.plan(req)).isInstanceOf(BusinessException.class).hasMessageContaining("交叉");
    }

    @Test
    void bothAreasSupportTheSuggestedTemplateDistances() {
        var patterns = new PatternService();
        var art = new ArtPlanner(patterns, offline, mock(OutlineClient.class));
        for (var city : List.of("北京", "西湖")) {
            for (var template : patterns.listTemplates()) {
                String key = template.get("key").toString();
                var route = art.plan(new ArtRequest(city,key,null,null,0d));
                assertThat(route.stops().get(0)).isEqualTo(route.stops().get(route.stops().size()-1));
                BookLibrary.check(route);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"上海", "南宁", "杭州"})
    void aCityInThePromptOverridesTheDefaultAndTheModel(String city) {
        var model = mock(OutlineClient.class);
        String text = "我想在" + city + "骑一个小狗图案";
        when(model.design(text)).thenReturn(
                new OutlineClient.Design("小狗", "其他", null, "dog", null, false, null));
        var art = new ArtPlanner(new PatternService(), offline, model);
        var service = new BookPlanner(new RouteService(null, offline), null, art);
        var book = service.plan(new BookRequest(null, "westlake", "riding", null, text));
        assertThat(book.title()).contains(city, "小狗");
        assertThat(book.path().get(0)).isEqualTo(book.path().get(book.path().size()-1));
        assertThat(book.distanceMeters()).isBetween(15000L, 21000L);
        double longitude = switch (city) {
            case "上海" -> 121.47;
            case "南宁" -> 108.34;
            default -> 120.14;
        };
        assertThat(book.path()).allSatisfy(xy -> assertThat(xy.get(0)).isBetween(longitude-.17, longitude+.17));
        assertThat(offline.covers(book.stops())).isTrue();
        BookLibrary.check(book);
    }

    @Test
    void offlineRouteCannotCrossRegions() {
        var sh = new Place("上海", 121.47, 31.23);
        var nn = new Place("南宁", 108.34, 22.82);
        assertThat(offline.covers(List.of(sh, nn))).isFalse();
        assertThatThrownBy(() -> offline.route(sh,nn,false)).isInstanceOf(BusinessException.class);
        var art = new ArtPlanner(new PatternService(),offline,mock(OutlineClient.class));
        assertThatThrownBy(() -> art.plan(new ArtRequest("北京",null,"上海和南宁小狗图案",18d,null)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("一个城市");
    }

    private Roadbook prompt(String s) {
        return planner.plan(new BookRequest(null, "westlake", "riding", null, s));
    }

    @Test
    void tourHasConsistentStepsAndElevations() {
        var book = prompt("环西湖一圈");
        assertThat(book.legs()).hasSize(5);
        assertThat(book.path().get(0)).isEqualTo(book.path().get(book.path().size()-1));
        assertThat(book.elevations()).hasSameSizeAs(book.path());
        assertThat(book.ascentMeters()).isPositive();
        assertThat(book.distanceMeters()).isBetween(11000L, 16000L)
                .isEqualTo(book.legs().stream().mapToLong(Roadbook.Leg::distanceMeters).sum());
        assertThat(book.durationSeconds()).isEqualTo(book.legs().stream().mapToLong(Roadbook.Leg::durationSeconds).sum());
        int start = 0;
        for (var leg : book.legs()) {
            assertThat(leg.start()).isEqualTo(start);
            assertThat(leg.end()).isGreaterThan(start);
            start = leg.end();
        }
        assertThat(start).isEqualTo(book.path().size()-1);
        assertThat(prompt("龙井爬坡").ascentMeters()).isGreaterThan(book.ascentMeters());
    }

    @Test
    void distanceAndTimeRequestsReturnMeasuredLoops() {
        var book = prompt("从断桥出发骑15公里左右");
        assertThat(book.stops().get(0).name()).isEqualTo("断桥残雪");
        assertThat(book.stops().get(0)).isEqualTo(book.stops().get(book.stops().size() - 1));
        assertThat(book.distanceMeters()).isBetween(12000L, 18000L);
        assertThat(prompt("骑行1小时").durationSeconds()).isBetween(2800L, 4400L);
        assertThatThrownBy(() -> prompt("从北京出发骑行 15 公里")).isInstanceOf(BusinessException.class);
    }

    @Test
    void returnJourneyUsesDirectedEdges() {
        var book = prompt("从湖滨公园出发骑行到断桥然后返回起点");
        assertThat(book.legs()).hasSize(2);
        assertThat(book.legs().get(0).distanceMeters()).isNotEqualTo(book.legs().get(1).distanceMeters());
    }

    @Test
    void walkersCanUseBaiCausewayButBicyclesTakeTheLongerRoute() {
        var bike = prompt("从断桥骑车到孤山");
        var foot = prompt("从断桥步行到孤山");
        assertThat(foot.mode()).isEqualTo("walking");
        assertThat(foot.legs().get(0).directions()).anyMatch(s -> s.contains("白堤"));
        assertThat(bike.legs().get(0).directions()).noneMatch(s -> s.contains("白堤"));
        assertThat(bike.distanceMeters()).isGreaterThan(foot.distanceMeters());
    }

    @ParameterizedTest
    @ValueSource(strings = {"riding", "walking"})
    void allLegsUseTheRequestedTravelMode(String mode) throws Exception {
        var regional = mock(RegionalRouter.class);
        var routes = new RouteService(regional, offline);
        boolean walking = mode.equals("walking");
        when(regional.route(any(), any(), eq(walking))).thenAnswer(call -> {
            Place a = call.getArgument(0), b = call.getArgument(1);
            var points = List.of(List.of(a.lng(), a.lat()), List.of(b.lng(), b.lat()));
            return new Segment(points, List.of(), 150, 60, List.of("直行"));
        });
        var result = routes.plan("120,30","120.2,30","120.1,30",mode);
        verify(regional, times(2)).route(any(), any(), eq(walking));
        verifyNoMoreInteractions(regional);
        assertThat(result).containsEntry("distanceMeters", 300L).containsEntry("pointCount", 3)
                .containsEntry("durationSeconds", 120L).containsEntry("mode", mode);
    }

    @Test
    void beijingAndLakeUseBuiltInGraphsWithTianditu() {
        var routes = new RouteService(null, offline);
        var result = routes.plan("116.3913,39.9075", "116.2779,39.9981", "116.3860,39.9258", "riding");
        assertThat(result.get("mode")).isEqualTo("riding");
        assertThat((long)result.get("distanceMeters")).isBetween(13000L, 38000L);
        var lake = planner.plan(new BookRequest(null, "tianditu", "riding", null, "环西湖一圈"));
        assertThat(lake.provider()).isEqualTo("tianditu");
        assertThat(lake.elevations()).hasSameSizeAs(lake.path());
    }

    @Test
    void browserTokenAloneSupportsBeijingPresetButOfflineMapRejectsIt() {
        var maps = new MapService(null, null, "", "");
        var service = new BookPlanner(new RouteService(null, offline), maps, null);
        var book = service.plan(new BookRequest(null, "tianditu", "riding", null, "从北京天安门经北海公园到颐和园"));
        assertThat(book.legs()).hasSize(2);
        assertThat(book.distanceMeters()).isBetween(15000L, 33000L);
        assertThatThrownBy(() -> service.plan(new BookRequest(null,"westlake","riding",
                List.of("116.3913,39.9065", "116.3860,39.9258"),null))).isInstanceOf(BusinessException.class);
    }

    @Test
    void disambiguatesLandmarksUsingTheFirstCity() {
        var maps = mock(MapService.class);
        var service = mock(RouteService.class);
        when(maps.geocode("北京天安门","")).thenReturn(List.of(Map.of("location","116.4,39.91","city","北京市")));
        when(maps.geocode("北海公园","北京市")).thenReturn(List.of(Map.of("location","116.39,39.93")));
        when(maps.geocode("颐和园","北京市")).thenReturn(List.of(Map.of("location","116.27,40")));
        new BookPlanner(service, maps, null).plan(new BookRequest(null, "tianditu", "riding", null, "从北京天安门经北海公园到颐和园"));
        verify(service).build(anyString(), eq("tianditu"), eq("riding"), argThat(points -> points.size() == 3));
    }

    @Test
    void invalidPointsAndUnroutableLegsFail() {
        assertThatThrownBy(() -> prompt("从断桥到断桥")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> prompt("去看日出")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> Place.parse("地点", "NaN,90")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> planner.plan(new BookRequest(null,"westlake","riding",
                List.of("北京","断桥"),null))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> offline.route(new Place("北京",116,39), planner.places().get(0), false))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void patternsStayClosedAfterRotation() {
        var patterns = new PatternService();
        assertThat(patterns.listTemplates()).hasSize(5);
        for (var template : patterns.listTemplates()) {
            var result = patterns.generate(template.get("key").toString(), "120.14,30.24", 10.0, 45.0);
            var path = (List<?>) result.get("path");
            assertThat(path.get(0)).isEqualTo(path.get(path.size()-1));
            assertThat(((Map<?,?>)result.get("stats")).get("perimeterKm")).isEqualTo(10d);
        }
        assertThatThrownBy(() -> patterns.generate("心形","1,",10d,0d)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> patterns.generate("星星",null,Double.NaN,0d)).isInstanceOf(BusinessException.class);
    }
}
