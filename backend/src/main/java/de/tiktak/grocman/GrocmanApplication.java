package de.tiktak.grocman;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point of the GrocMan backend. Scheduling is switched on here, for all modules: every {@code @Scheduled} method
 * takes the time from the {@code Clock} and does its work in transactions of its own, never in that of a request.
 */
@SpringBootApplication
@EnableScheduling
public class GrocmanApplication {

    public static void main(String[] args) {
        SpringApplication.run(GrocmanApplication.class, args);
    }
}
