package vn.chuyennghe;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test") // dùng H2 (application-test.yml) nên chạy được mà không cần database thật
class ChuyenNgheApplicationTests {

	@Test
	void contextLoads() {
	}

}
