package com.campus.market;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 校园集市 —— 校园闲置交易与社区互动平台（服务端入口）。
 *
 * @author 段浩
 */
@SpringBootApplication
@MapperScan("com.campus.market.mapper")
@EnableAsync
@EnableScheduling
public class CampusMarketApplication {

    public static void main(String[] args) {
        SpringApplication.run(CampusMarketApplication.class, args);
    }
}
