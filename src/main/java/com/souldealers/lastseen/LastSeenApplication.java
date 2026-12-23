package com.souldealers.lastseen;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class LastSeenApplication {

    public static void main(String[] args) {
        SpringApplication.run(LastSeenApplication.class, args);
    }

}
