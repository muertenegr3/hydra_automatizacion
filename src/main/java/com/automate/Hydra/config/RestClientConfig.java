package com.automate.Hydra.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class RestClientConfig {

    @Bean("crudRestClient")
    public RestClient crudRestClient(
            @Value("${hydra.crud.base-url}") String baseUrl) {
        return builder(baseUrl, "application/json", 120_000).build();
    }

    @Bean("geoRestClient")
    public RestClient geoRestClient(
            @Value("${hydra.geo.base-url}") String baseUrl) {
        return builder(baseUrl, "application/json", 120_000).build();
    }

    @Bean("securityRestClient")
    public RestClient securityRestClient(
            @Value("${hydra.security.base-url}") String baseUrl) {
        return builder(baseUrl, "text/plain", 20_000).build();
    }

    private RestClient.Builder builder(String baseUrl, String accept, int readTimeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(15_000);
        factory.setReadTimeout(readTimeoutMs);

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader("Accept", accept);
    }
}
