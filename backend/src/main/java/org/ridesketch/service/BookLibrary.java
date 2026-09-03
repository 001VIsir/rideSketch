package org.ridesketch.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ridesketch.common.BusinessException;
import org.ridesketch.domain.*;
import org.ridesketch.infrastructure.mapper.BookMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class BookLibrary {
    private final BookMapper mapper;
    private final ObjectMapper json;

    public record Entry(long id, LocalDateTime createdAt, Roadbook book) {}

    public Entry save(long userId, Roadbook book) {
        check(book);
        var row = new SavedBook();
        row.setUserId(userId);
        row.setCreatedAt(LocalDateTime.now());
        try {
            row.setPayload(json.writeValueAsString(book));
        } catch (JsonProcessingException e) {
            throw new BusinessException("无法保存此路书");
        }
        mapper.insert(row);
        return new Entry(row.getId(), row.getCreatedAt(), book);
    }

    public static void check(Roadbook book) {
        int size = book.path().size();
        if (book.legs().size() != book.stops().size() - 1 ||
                (!book.elevations().isEmpty() && book.elevations().size() != size))
            throw new BusinessException("路书分段或海拔数据不完整");
        for (var leg : book.legs()) {
            if (leg.start() < 0 || leg.end() <= leg.start() || leg.end() >= size ||
                leg.distanceMeters() <= 0 || leg.durationSeconds() <= 0 || leg.directions() == null)
                throw new BusinessException("无效的路段数据");
        }
        for (var p : book.path()) new Place("轨迹点", p.get(0), p.get(1));
        if (book.elevations().stream().anyMatch(h -> !Double.isFinite(h))) throw new BusinessException("海拔数据错误");
    }

    public List<Entry> list(long userId) {
        return mapper.selectList(new LambdaQueryWrapper<SavedBook>().eq(SavedBook::getUserId, userId)
                        .orderByDesc(SavedBook::getId)).stream()
                .map(row -> {
                    try {
                        return new Entry(row.getId(), row.getCreatedAt(), json.readValue(row.getPayload(), Roadbook.class));
                    } catch (JsonProcessingException e) {
                        throw new BusinessException("读取路书失败");
                    }
                }).toList();
    }

    public void remove(long userId, long id) {
        int count = mapper.delete(new LambdaQueryWrapper<SavedBook>()
                .eq(SavedBook::getUserId, userId).eq(SavedBook::getId, id));
        if (count == 0) throw new BusinessException("路书不存在");
    }
}
