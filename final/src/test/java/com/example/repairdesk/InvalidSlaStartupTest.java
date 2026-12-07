package com.example.repairdesk;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InvalidSlaStartupTest {

    @Test
    void urgentSlaNotShorterThanNormalStopsStartup() {
        assertThatThrownBy(() -> {
            try (ConfigurableApplicationContext ignored = new SpringApplicationBuilder(RepairDeskApplication.class)
                    .web(WebApplicationType.NONE)
                    .run("--repair.sla.urgent=60h")) {
                // startup must fail before this block can finish
            }
        })
                .hasRootCauseInstanceOf(IllegalArgumentException.class)
                .hasRootCauseMessage("repair.sla.urgent must be less than repair.sla.normal");
    }
}
