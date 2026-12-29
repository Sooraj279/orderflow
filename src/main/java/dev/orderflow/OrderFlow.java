package dev.orderflow;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import redis.clients.jedis.JedisPooled;

@SpringBootApplication
@EnableScheduling
public class OrderFlow {
    static final String STREAM = "orderflow:v1";

    public static void main(String[] args) {
        SpringApplication.run(OrderFlow.class, args);
    }

    @Bean
    JedisPooled redis(@Value("${REDIS_HOST:127.0.0.1}") String host) {
        return new JedisPooled(host, 6379);
    }
}
