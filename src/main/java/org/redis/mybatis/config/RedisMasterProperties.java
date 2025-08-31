package org.redis.mybatis.config;


import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;


@Component
@ConfigurationProperties(prefix = "spring.data.redis.master")
@Data
public class RedisMasterProperties {

    private String host;
    private int port;
    private String password;

}
