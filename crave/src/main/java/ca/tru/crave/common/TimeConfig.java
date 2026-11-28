package ca.tru.crave.common;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The restaurant works in its own local time zone (Kamloops, BC). A Clock bean
 * lets tests control "now".
 */
@Configuration
public class TimeConfig {

    @Bean
    public ZoneId restaurantZone(@Value("${crave.time-zone:America/Vancouver}") String zone) {
        return ZoneId.of(zone);
    }

    @Bean
    public Clock clock(ZoneId restaurantZone) {
        return Clock.system(restaurantZone);
    }
}
