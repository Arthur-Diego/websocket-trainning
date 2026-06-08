package com.example.websocket.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO (Data Transfer Object) que representa uma mensagem trafegada via WebSocket.
 * O Spring serializa/desserializa automaticamente para JSON ao enviar/receber.
 *
 * As anotações do Lombok geram em tempo de compilação:
 *   - @Data: getters, setters, equals, hashCode e toString
 *   - @NoArgsConstructor: construtor sem argumentos (necessário para Jackson)
 *   - @AllArgsConstructor: construtor com todos os campos
 *   - @Builder: padrão Builder para criar instâncias de forma fluente
 *
 * DTO (Data Transfer Object) that represents a message exchanged via WebSocket.
 * Spring automatically serializes/deserializes it to JSON when sending/receiving.
 *
 * Lombok annotations generate at compile time:
 *   - @Data: getters, setters, equals, hashCode and toString
 *   - @NoArgsConstructor: no-args constructor (required by Jackson)
 *   - @AllArgsConstructor: constructor with all fields
 *   - @Builder: Builder pattern to create instances fluently
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatMessage {

    // Tipo da mensagem (CHAT, JOIN, LEAVE)
    // Message type (CHAT, JOIN, LEAVE)
    private MessageType type;

    // Conteúdo (texto) da mensagem
    // Message content (text)
    private String content;

    // Nome de quem enviou
    // Sender's name
    private String sender;

    // Momento em que a mensagem foi processada pelo servidor
    // Time when the server processed the message
    private LocalDateTime timestamp;

    // Lista de usuários online — preenchida apenas em mensagens do tipo USERS.
    // Online users list — only populated in USERS-type messages.
    private List<String> onlineUsers;
}
