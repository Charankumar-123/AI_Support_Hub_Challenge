package com.supportplatform.voice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@SpringBootApplication
@EnableDiscoveryClient
public class VoiceStreamingServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(VoiceStreamingServiceApplication.class, args);
    }
}
