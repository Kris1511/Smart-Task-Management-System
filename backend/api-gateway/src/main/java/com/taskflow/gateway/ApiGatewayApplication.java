package com.taskflow.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;

import com.taskflow.common.config.TimeConfig;
import com.taskflow.common.error.ApiErrorAttributes;
import com.taskflow.common.error.ErrorResponseWriter;
import com.taskflow.common.web.CorrelationIdFilter;

/**
 * TaskFlow API gateway: the only backend process a browser talks to. Unlike the services it lives in its own package,
 * so component scanning does not pick up the services' shared security and database configuration; the few shared parts
 * it uses are imported by name.
 */
@SpringBootApplication
@EnableConfigurationProperties(GatewayProperties.class)
@Import({ TimeConfig.class, CorrelationIdFilter.class, ErrorResponseWriter.class, ApiErrorAttributes.class })
public class ApiGatewayApplication {

	public static void main(String[] args) {
		SpringApplication.run(ApiGatewayApplication.class, args);
	}
}
