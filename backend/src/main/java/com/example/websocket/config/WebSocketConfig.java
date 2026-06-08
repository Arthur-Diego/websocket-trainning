package com.example.websocket.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * Configuração central do WebSocket com STOMP.
 *
 * STOMP (Simple Text Oriented Messaging Protocol) é um sub-protocolo
 * de mensageria que roda em cima do WebSocket. Ele oferece um modelo
 * publish/subscribe (tópicos), o que é o padrão de mercado em projetos Spring.
 *
 * Central WebSocket configuration with STOMP.
 *
 * STOMP (Simple Text Oriented Messaging Protocol) is a messaging
 * sub-protocol that runs on top of WebSocket. It provides a
 * publish/subscribe model (topics), which is the industry standard in Spring projects.
 */
@Configuration
@EnableWebSocketMessageBroker // Habilita o broker de mensagens WebSocket / Enables the WebSocket message broker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    /**
     * Configura o broker de mensagens (in-memory neste exemplo).
     *
     * - "/topic": prefixo dos destinos para os quais o servidor envia
     *   mensagens em broadcast para todos os assinantes (pub/sub).
     * - "/app": prefixo das mensagens que chegam DO cliente PARA o servidor
     *   (roteadas aos métodos anotados com @MessageMapping no Controller).
     *
     * Configures the message broker (in-memory in this example).
     *
     * - "/topic": prefix of destinations to which the server broadcasts
     *   messages to all subscribers (pub/sub).
     * - "/app": prefix of messages coming FROM the client TO the server
     *   (routed to methods annotated with @MessageMapping in the Controller).
     */
    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        // "/topic" → broadcast (pub/sub) para todos. "/queue" → destinos por-usuário
        // (usado pelo histórico enviado só para quem acabou de entrar, via /user/queue/...).
        // "/topic" → broadcast (pub/sub) to everyone. "/queue" → per-user destinations
        // (used by the history sent only to the joining user, via /user/queue/...).
        config.enableSimpleBroker("/topic", "/queue");
        config.setApplicationDestinationPrefixes("/app");
    }

    /**
     * Registra o endpoint STOMP que o cliente vai usar para abrir a conexão.
     *
     * - "/ws": URL pública do endpoint (ws://localhost:8080/ws).
     * - setAllowedOriginPatterns("*"): libera CORS para o frontend Angular.
     *   Em produção, restrinja para o domínio real do seu frontend.
     * - withSockJS(): fallback automático para navegadores sem suporte a WebSocket.
     *
     * Registers the STOMP endpoint the client will use to open the connection.
     *
     * - "/ws": public URL of the endpoint (ws://localhost:8080/ws).
     * - setAllowedOriginPatterns("*"): allows CORS for the Angular frontend.
     *   In production, restrict it to the actual frontend domain.
     * - withSockJS(): automatic fallback for browsers without WebSocket support.
     */
    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns("*")
                .withSockJS();
    }
}
