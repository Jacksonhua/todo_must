package com.duotodo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 「双人 Todo」后端入口。
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class DuotodoApplication {

    public static void main(String[] args) {
        SpringApplication.run(DuotodoApplication.class, args);
    }
}
