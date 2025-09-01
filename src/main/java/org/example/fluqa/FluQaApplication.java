package org.example.fluqa;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class FluQaApplication {
    public static void main(String[] args) {
        SpringApplication.run(FluQaApplication.class, args);
        System.out.println("Flu QA service started at http://localhost:8080");
    }
}
