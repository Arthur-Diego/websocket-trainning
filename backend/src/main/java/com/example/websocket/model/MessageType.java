package com.example.websocket.model;

/**
 * Enum que classifica o tipo de cada mensagem trafegada via WebSocket.
 * Útil para o frontend renderizar diferente um chat normal (CHAT),
 * uma entrada de usuário (JOIN) ou uma saída de usuário (LEAVE).
 *
 * Enum that classifies the type of each message exchanged via WebSocket.
 * Useful for the frontend to render differently a normal chat (CHAT),
 * a user join (JOIN), or a user leave (LEAVE).
 */
public enum MessageType {
    CHAT,   // Mensagem comum de chat / Regular chat message
    JOIN,   // Usuário entrou na sala / User joined the room
    LEAVE,  // Usuário saiu da sala  / User left the room
    TYPING, // "Fulano está digitando..." (efêmera, não vira histórico) / "X is typing..." (ephemeral, no history)
    USERS   // Lista de usuários online da sala / Online users list of the room
}