package cn.edu.ljcul.live;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@MapperScan("cn.edu.ljcul.live.mapper")
@EnableAsync
@EnableScheduling
public class LivePlatformApplication {

    public static void main(String[] args) {
        SpringApplication.run(LivePlatformApplication.class, args);
    }
}
