package vn.chuyennghe;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ChuyenNgheApplication {

	public static void main(String[] args) {
		SpringApplication.run(ChuyenNgheApplication.class, args);
	}

}