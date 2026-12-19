package de.tiktak.grocman.files.config;

import de.tiktak.grocman.files.domain.FileService;
import de.tiktak.grocman.files.persistence.MariaDbBinaryUploads;
import jakarta.servlet.MultipartConfigElement;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Multipart limits of the servlet container from the one constant {@link FileService#MAX_SIZE_BYTES} (API-C-10),
 * replacing Spring Boot's {@code spring.servlet.multipart.*}. A larger upload is refused while it is read: 413
 * {@code PAYLOAD_TOO_LARGE}. For MariaDB the binary protocol for statement parameters ({@link MariaDbBinaryUploads}).
 */
@Configuration(proxyBeanMethods = false)
public class FilesConfig {

    /** Room for the multipart boundaries and part headers around the one file. */
    private static final long MULTIPART_OVERHEAD_BYTES = 64 * 1024;

    /** Static: a post-processor must exist before the data source is created. */
    @Bean
    static MariaDbBinaryUploads mariaDbBinaryUploads() {
        return new MariaDbBinaryUploads();
    }

    @Bean
    MultipartConfigElement multipartConfigElement() {
        return new MultipartConfigElement("", FileService.MAX_SIZE_BYTES,
                FileService.MAX_SIZE_BYTES + MULTIPART_OVERHEAD_BYTES, FileService.MAX_SIZE_BYTES);
    }
}
