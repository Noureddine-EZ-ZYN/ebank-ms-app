package net.noureddine.customerservice;

import net.noureddine.customerservice.support.TestJwtConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestJwtConfig.class)
class CustomerServiceApplicationTests {

    @Test
    void contextLoads() {
    }

}
