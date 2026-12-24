package com.dvicheck.backend;

import org.springframework.test.context.ActiveProfiles;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
@ActiveProfiles("test") // dummy secrets from src/test/resources/application-test.yml (Day 39)
class BackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
