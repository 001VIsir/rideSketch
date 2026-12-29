package org.ridesketch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:ridesketch_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.sql.init.mode=always", "app.outline.script="
})
@AutoConfigureMockMvc
class BookApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    private static final String BOOKS = "/api/v2/roadbooks";

    private JsonNode send(String url, Object payload, String token) throws Exception {
        String response = mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(payload)).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(response).path("data");
    }

    @Test
    void guideSearchReturnsRelevantPublicPassages() throws Exception {
        mvc.perform(get(BOOKS + "/guide").param("q", "图案骑行能指定起点吗"))
                .andExpect(jsonPath("$.data[0].title").value("指定起点与途经点"));
        mvc.perform(get(BOOKS + "/guide").param("q", "导出 GPX"))
                .andExpect(jsonPath("$.data[0].title").value("导出 GPX 轨迹与保存路书"));
        mvc.perform(get(BOOKS + "/guide").param("q", "星际航行"))
                .andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(get(BOOKS + "/guide").param("q", "a".repeat(121)))
                .andExpect(jsonPath("$.success").value(false));
    }

    private String register(String name) throws Exception {
        send("/api/v2/auth/register", Map.of("username",name,"password","testonly","email",name+"@example.test"),"");
        return send("/api/v2/auth/login",Map.of("usernameOrEmail",name,"password","testonly"),"").path("token").asText();
    }

    @Test
    void beijingDogPromptWorksOfflineAndExportsTheMatchedLoop() throws Exception {
        var dog = send(BOOKS + "/plan", Map.of("provider","westlake","mode","riding",
                "prompt","我想在北京骑一个小狗图案"), "");
        assertThat(dog.path("art").path("name").asText()).isEqualTo("小狗");
        assertThat(dog.path("art").path("source").asText()).isEqualTo("本地轮廓");
        assertThat(dog.path("distanceMeters").asLong()).isBetween(15000L,21000L);
        var path = dog.get("path");
        assertThat(path.size()).isGreaterThan(100);
        assertThat(path.get(0)).isEqualTo(path.get(path.size()-1));
        assertThat(path.get(0).get(0).asDouble()).isBetween(116.23,116.49);
        assertThat(dog.get("elevations").size()).isEqualTo(path.size());
        String gpx = send(BOOKS + "/gpx", dog, "").asText();
        assertThat(gpx.split("<trkpt ").length-1).isEqualTo(path.size());
        var manual = send("/api/v2/routes/pattern/ride",
                Map.of("city","北京","pattern","dog","distanceKm",18), "");
        assertThat(manual.get("path")).isEqualTo(path);
    }

    private JsonNode plan() throws Exception {
        return send(BOOKS + "/plan", Map.of("title", "A < B & 西湖", "mode","riding","provider","westlake",
                "stops", List.of("断桥","岳王庙","曲院风荷")), "");
    }

    @Test
    void libraryKeepsAccountsSeparate() throws Exception {
        mvc.perform(get(BOOKS)).andExpect(status().isUnauthorized());
        String a = register("alice"), b = register("bob");
        var book = plan();
        var id = send(BOOKS, book, a).path("id").asLong();
        assertThat(id).isPositive();
        mvc.perform(get(BOOKS).header("Authorization", "Bearer " + b)).andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(delete(BOOKS + "/" + id).header("Authorization", "Bearer " + b))
                .andExpect(jsonPath("$.success").value(false));
        mvc.perform(get(BOOKS).header("Authorization", "Bearer " + a))
                .andExpect(jsonPath("$.data[0].book.title").value("A < B & 西湖"));
        mvc.perform(delete(BOOKS + "/" + id).header("Authorization", "Bearer " + a))
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void gpxContainsAllPointsAndEscapesNames() throws Exception {
        var book = plan();
        var gpx = send(BOOKS + "/gpx", book, "").asText();
        var xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(
                new ByteArrayInputStream(gpx.getBytes(StandardCharsets.UTF_8)));
        assertThat(xml.getElementsByTagName("trkpt").getLength()).isEqualTo(book.get("path").size());
        assertThat(xml.getElementsByTagName("wpt").getLength()).isEqualTo(3);
        assertThat(xml.getElementsByTagName("trk").item(0).getTextContent()).contains("A < B & 西湖");
    }

    @Test
    void badPlanRejected() throws Exception {
        mvc.perform(post(BOOKS + "/plan").contentType(MediaType.APPLICATION_JSON)
                .content("{\"provider\":\"westlake\",\"mode\":\"driving\"}"))
                .andExpect(jsonPath("$.success").value(false));
    }
}
