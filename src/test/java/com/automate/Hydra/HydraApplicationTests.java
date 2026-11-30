package com.automate.Hydra;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "hydra.reportes.automaticos.enabled=false")
class HydraApplicationTests {

	@Test
	void contextLoads() {
	}

}
