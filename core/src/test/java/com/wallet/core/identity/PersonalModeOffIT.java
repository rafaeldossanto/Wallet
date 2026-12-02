package com.wallet.core.identity;

import com.wallet.core.TestClockConfiguration;
import com.wallet.core.TestMailConfiguration;
import com.wallet.core.TestMockMvc;
import com.wallet.core.TestcontainersConfiguration;
import com.wallet.core.identity.controller.ClientAddress;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** With the personal mode off the route does not exist for anyone, and it creates nothing. */
@SpringBootTest(properties = "wallet.personal-mode.enabled=false")
@Import({TestcontainersConfiguration.class, TestClockConfiguration.class, TestMailConfiguration.class})
class PersonalModeOffIT {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void answers404AndCreatesNoUser() throws Exception {
        long before = jdbc.queryForObject("select count(*) from users", Long.class);

        TestMockMvc.of(context).perform(post("/internal/auth/personal").header(ClientAddress.HEADER, "127.0.0.1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("auth.personal_mode_off"));

        assertThat(jdbc.queryForObject("select count(*) from users", Long.class)).isEqualTo(before);
    }
}
