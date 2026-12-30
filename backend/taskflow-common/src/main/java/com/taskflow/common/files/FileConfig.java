package com.taskflow.common.files;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.servlet.MultipartConfigFactory;
import org.springframework.boot.servlet.autoconfigure.MultipartProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import jakarta.servlet.MultipartConfigElement;

/** Active only in services that import taskflow-files-defaults.yml. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty("taskflow.files.directory")
@EnableConfigurationProperties(FileProperties.class)
public class FileConfig {

	@Bean
	FileStore fileStore(FileProperties settings) {
		return new FileStore(settings);
	}

	/** Spring Boot's own settings ({@code spring.servlet.multipart.*}), with the store's folder for arriving uploads. */
	@Bean
	MultipartConfigElement multipartConfig(MultipartProperties limits, FileStore files) {
		MultipartConfigFactory factory = new MultipartConfigFactory();
		factory.setMaxFileSize(limits.getMaxFileSize());
		factory.setMaxRequestSize(limits.getMaxRequestSize());
		factory.setLocation(files.incoming().toString());
		return factory.createMultipartConfig();
	}
}
