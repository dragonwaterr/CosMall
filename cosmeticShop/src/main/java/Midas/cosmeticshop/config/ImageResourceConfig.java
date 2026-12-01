package Midas.cosmeticshop.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Paths;

/* 업로드한 이미지(file.upload-dir)를 /images/** 로 제공한다. 없으면 classpath static/images 에서 찾는다 */
@Configuration
public class ImageResourceConfig implements WebMvcConfigurer {

    private final String uploadLocation;

    public ImageResourceConfig(@Value("${file.upload-dir}") String uploadDir) {
        String uri = Paths.get(uploadDir).toAbsolutePath().normalize().toUri().toString();
        this.uploadLocation = uri.endsWith("/") ? uri : uri + "/"; // 디렉터리 위치는 /로 끝나야 한다
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/images/**")
            .addResourceLocations(uploadLocation, "classpath:/static/images/");
    }
}
