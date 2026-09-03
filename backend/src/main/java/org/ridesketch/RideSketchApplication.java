package org.ridesketch;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(exclude = org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration.class)
@MapperScan("org.ridesketch.infrastructure.mapper")
public class RideSketchApplication {

    public static void main(String[] args) {
        SpringApplication.run(RideSketchApplication.class, args);
    }
}
