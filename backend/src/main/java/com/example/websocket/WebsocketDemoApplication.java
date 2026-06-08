package com.example.websocket;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Classe principal — ponto de entrada da aplicação Spring Boot.
 * A anotação @SpringBootApplication combina:
 *   - @Configuration: marca a classe como fonte de definições de beans
 *   - @EnableAutoConfiguration: ativa a auto-configuração do Spring Boot
 *   - @ComponentScan: varre o pacote atual e subpacotes em busca de componentes
 *
 * Main class — entry point of the Spring Boot application.
 * The @SpringBootApplication annotation combines:
 *   - @Configuration: marks the class as a source of bean definitions
 *   - @EnableAutoConfiguration: enables Spring Boot's auto-configuration
 *   - @ComponentScan: scans the current package and sub-packages for components
 */
@SpringBootApplication
public class WebsocketDemoApplication {

    public static void main(String[] args) {
        // Inicializa o contexto do Spring e sobe o servidor Tomcat embarcado.
        // Initializes the Spring context and starts the embedded Tomcat server.
        SpringApplication.run(WebsocketDemoApplication.class, args);
    }
}
