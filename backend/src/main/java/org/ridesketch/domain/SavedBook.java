package org.ridesketch.domain;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("app_roadbook")
public class SavedBook {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String payload;
    private LocalDateTime createdAt;
}
