package com.manacommunity.iot;

import org.springframework.context.annotation.Import;
import com.manacommunity.common.exception.GlobalExceptionHandler;
import com.manacommunity.common.util.SecurityErrorWriter;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@Import(GlobalExceptionHandler.class)
@ComponentScan(basePackages = {
        "com.manacommunity.iot",
        "com.manacommunity.common.security"
})
@EntityScan(basePackages = {
        "com.manacommunity.iot",
        "com.manacommunity.common.model",
        "com.manacommunity.common.user.model"
})
@EnableJpaRepositories(basePackages = {
        "com.manacommunity.iot",
        "com.manacommunity.common.repository",
        "com.manacommunity.common.user.repository"
})
public class IotApplication {

    public static void main(String[] args) {
        SpringApplication.run(IotApplication.class, args);
    }

    @Bean
    public SecurityErrorWriter securityErrorWriter() {
        return new SecurityErrorWriter();
    }
}
