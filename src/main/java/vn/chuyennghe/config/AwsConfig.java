package vn.chuyennghe.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * Bean kết nối dịch vụ AWS, chỉ nạp khi chạy profile {@code aws}.
 * Thông tin xác thực lấy từ default provider chain: trên Elastic Beanstalk là IAM instance profile (trong AWS Academy là LabInstanceProfile → LabRole), không có access key trong code/cấu hình;
 * ở máy local có thể dùng {@code aws configure} hoặc biến môi trường AWS_ACCESS_KEY_ID/AWS_SECRET_ACCESS_KEY.
 */
@Configuration
@Profile("aws")
public class AwsConfig {

    @Bean(destroyMethod = "close")
    S3Client s3Client(@Value("${app.aws.region:${AWS_REGION:ap-southeast-1}}") String region) {
        return S3Client.builder().region(Region.of(region)).build();
    }
}
