package org.ridesketch;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.ridesketch.common.BusinessException;
import org.ridesketch.domain.Place;
import org.ridesketch.infrastructure.MapHttpClient;
import org.ridesketch.service.*;
import org.mockito.ArgumentCaptor;
import java.net.URI;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MapIntegrationTest {
    private final ObjectMapper json = new ObjectMapper();
    private final MapHttpClient http = mock(MapHttpClient.class);
    private final MapService maps = new MapService(http, json, "https://api.tianditu.gov.cn", "local-test");

    @Test
    void encodesTiandituGeocodingAndConvertsResults() throws Exception {
        when(http.get(any(), eq("天地图"))).thenReturn(
                json.readTree("""
                    {"location":{"lon":116.39,"lat":39.91,"level":"地名地址"},"status":"0"}
                    """),
                json.readTree("""
                    {"status":"0","result":{"formatted_address":"北京市东城区","addressComponent":{"city":"北京市","county":"东城区"}}}
                    """),
                json.readTree("""
                    {"status":{"infocode":1000},"pois":[{"name":"北海公园","lonlat":"116.386,39.926","address":"文津街"}]}
                    """));
        assertThat(maps.geocode("天安门", "北京市").get(0)).containsEntry("location","116.39,39.91");
        assertThat(maps.regeo("116.39,39.91")).containsEntry("city","北京市").containsEntry("district","东城区");
        assertThat(maps.search("北海公园", "北京").get(0)).containsEntry("name","北海公园");
        var capture = ArgumentCaptor.forClass(URI.class);
        verify(http, times(3)).get(capture.capture(), eq("天地图"));
        var calls = capture.getAllValues();
        assertThat(calls.get(0).getHost()).isEqualTo("api.tianditu.gov.cn");
        assertThat(calls.get(0).getQuery()).contains("ds=", "北京市天安门", "tk=local-test");
        assertThat(calls.get(1).getQuery()).contains("postStr=", "type=geocode");
        assertThat(calls.get(2).getPath()).isEqualTo("/v2/search");
        assertThat(calls.get(2).getQuery()).contains("type=query", "queryType");
    }

    @Test
    void missingTokenDoesNotSendRequestsAndUpstreamErrorsAreSanitized() throws Exception {
        var disabled = new MapService(http,json,"https://api.tianditu.gov.cn","");
        assertThatThrownBy(() -> disabled.geocode("北京", null)).hasMessageContaining("TIANDITU_SERVER_TK");
        verifyNoInteractions(http);
        when(http.get(any(), any())).thenReturn(json.readTree("{\"status\":\"1\",\"msg\":\"sensitive\"}"));
        assertThatThrownBy(() -> maps.geocode("北京",null)).isInstanceOf(BusinessException.class)
                .hasMessageNotContaining("sensitive").hasMessageNotContaining("local-test");
    }

    @Test
    void graphHopperUsesBikeAndFootProfilesWithLatLonRequestsAndLonLatResponses() throws Exception {
        var router = new RegionalRouter(http, "http://127.0.0.1:8989");
        when(http.get(any(), any())).thenReturn(json.readTree("""
                {"paths":[{"points":{"coordinates":[[121.5,31.2],[121.6,31.3]]},
                "distance":15001.4,"time":3210000,"instructions":[{"text":"沿江骑行"}]}]}
                """));
        Place from = new Place("甲",121.5,31.2), to = new Place("乙",121.6,31.3);
        var route = router.route(from,to,false);
        assertThat(route.durationSeconds()).isEqualTo(3210);
        assertThat(route.path().get(0)).containsExactly(121.5,31.2);
        router.route(from,to,true);
        var args = ArgumentCaptor.forClass(URI.class);
        verify(http, times(2)).get(args.capture(), anyString());
        assertThat(args.getAllValues().get(0).getQuery()).contains("profile=bike","point=31.2,121.5","points_encoded=false");
        assertThat(args.getAllValues().get(1).getQuery()).contains("profile=foot");
    }
}
