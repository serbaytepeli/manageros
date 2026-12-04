package com.manageros.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ManagerAiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ManagerAiApplication.class, args);
    }
}
