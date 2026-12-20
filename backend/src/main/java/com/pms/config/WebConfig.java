package com.pms.config;

import com.pms.security.DataScopeInterceptor;
import com.pms.security.DataScopeService;
import org.springframework.beans.factory.ObjectProvider;
import java.nio.file.Paths;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 把 uploads 目录映射为 /uploads/**，便于前端直接展示图片。 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final String uploadDir;
    private final ObjectProvider<DataScopeService> dataScopeServiceProvider;

    public WebConfig(@Value("${app.upload-dir:./uploads}") String uploadDir,
                     ObjectProvider<DataScopeService> dataScopeServiceProvider) {
        this.uploadDir = uploadDir;
        this.dataScopeServiceProvider = dataScopeServiceProvider;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 切片测试（无 DataScopeService）时不注册；完整应用注册统一数据范围拦截器
        DataScopeService dataScopeService = dataScopeServiceProvider.getIfAvailable();
        if (dataScopeService != null) {
            registry.addInterceptor(new DataScopeInterceptor(dataScopeService)).addPathPatterns("/api/**");
        }
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = Paths.get(uploadDir).toAbsolutePath().normalize().toUri().toString();
        registry.addResourceHandler("/uploads/**").addResourceLocations(location);
    }
}