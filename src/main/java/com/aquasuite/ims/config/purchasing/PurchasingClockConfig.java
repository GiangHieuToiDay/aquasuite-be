package com.aquasuite.ims.config.purchasing;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class PurchasingClockConfig {

    public static final ZoneId STORE_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Bean("purchasingClock")
    public Clock purchasingClock() {
        return Clock.system(STORE_ZONE);
    }
}
