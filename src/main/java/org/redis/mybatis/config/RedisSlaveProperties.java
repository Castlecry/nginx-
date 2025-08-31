package org.redis.mybatis.config;


import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import lombok.Data;

@Component
@ConfigurationProperties(prefix = "spring.data.redis.slave")
@Data
public class RedisSlaveProperties {
    private String host;
    private int port;
    private String password;
}