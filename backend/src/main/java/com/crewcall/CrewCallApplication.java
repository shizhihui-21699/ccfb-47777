package com.crewcall;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 影视拍摄通告单排期系统 —— 后端启动类。
 *
 * <p>启动后 {@code ScheduleService} 会用内置剧本数据（约 290 场）自动跑一次优化排期，
 * 前端打开即可看到结果；所有排期状态保存在内存中，通过 /api/* 操作。
 */
@SpringBootApplication
public class CrewCallApplication {

    public static void main(String[] args) {
        SpringApplication.run(CrewCallApplication.class, args);
    }
}
