package com.wellness.healthdoc;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    /** One shared source of "now". Code that needs the time takes a Clock, so tests can replace it with a fixed one. */
    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
