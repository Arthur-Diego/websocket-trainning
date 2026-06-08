package com.example.websocket.listener;

import com.example.websocket.model.ChatMessage;
import com.example.websocket.model.MessageType;
import com.example.websocket.service.ChatRoomService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Listener de eventos do ciclo de vida das sessões WebSocket.
 *
 * Por que isso é importante em projetos reais?
 *  - O cliente normalmente envia uma mensagem JOIN quando entra, mas
 *    NÃO consegue enviar LEAVE de forma confiável (ex.: fechou o navegador,
 *    perdeu internet, kill do processo).
 *  - Por isso o servidor escuta o SessionDisconnectEvent e dispara o LEAVE
 *    para todos os clientes — garantindo um chat consistente.
 *
 * Lifecycle event listener for WebSocket sessions.
 *
 * Why is this important in real-world projects?
 *  - The client usually sends a JOIN message when entering, but
 *    CANNOT reliably send LEAVE (e.g., closing the browser,
 *    losing the network, killing the process).
 *  - That's why the server listens for SessionDisconnectEvent and dispatches
 *    LEAVE to all clients — ensuring a consistent chat state.
 */
@Slf4j
@Component
@RequiredArgsConstructor // Gera construtor para injeção dos campos finais / Generates constructor for final field injection
public class WebSocketEventListener {

    // Template do Spring para enviar mensagens manualmente para qualquer destino.
    // Spring template to manually send messages to any destination.
    private final SimpMessageSendingOperations messagingTemplate;

    // Estado em memória (presença), compartilhado com o ChatController.
    // In-memory state (presence), shared with the ChatController.
    private final ChatRoomService chatRoomService;

    /**
     * Disparado quando uma nova sessão WebSocket é estabelecida.
     * Útil para logs/auditoria.
     *
     * Triggered when a new WebSocket session is established.
     * Useful for logs/auditing.
     */
    @EventListener
    public void handleWebSocketConnectListener(SessionConnectedEvent event) {
        log.info("Nova conexão WebSocket recebida / New WebSocket connection received");
    }

    /**
     * Disparado quando uma sessão WebSocket é encerrada (qualquer motivo).
     * Recupera o username salvo no momento do JOIN e notifica todos.
     *
     * Triggered when a WebSocket session is closed (for any reason).
     * Retrieves the username saved at JOIN time and notifies everyone.
     */
    @EventListener
    public void handleWebSocketDisconnectListener(SessionDisconnectEvent event) {
        // Envolve a mensagem do evento em um accessor STOMP para ler atributos.
        // Wraps the event's message in a STOMP accessor to read its attributes.
        StompHeaderAccessor headerAccessor = StompHeaderAccessor.wrap(event.getMessage());

        String username = headerAccessor.getSessionAttributes() != null
                ? (String) headerAccessor.getSessionAttributes().get("username")
                : null;

        // Recupera a sala salva no JOIN (addUserToRoom). Null = usuário do chat público.
        // Retrieves the room saved at JOIN time (addUserToRoom). Null = public chat user.
        String roomId = headerAccessor.getSessionAttributes() != null
                ? (String) headerAccessor.getSessionAttributes().get("roomId")
                : null;

        if (username != null) {
            log.info("Usuário desconectado / User disconnected: {}", username);

            // Monta a mensagem de saída e publica para todos os assinantes.
            // Builds the leave message and publishes it to all subscribers.
            ChatMessage chatMessage = ChatMessage.builder()
                    .type(MessageType.LEAVE)
                    .sender(username)
                    .timestamp(LocalDateTime.now())
                    .build();

            // Destino correto: se o usuário estava em uma sala, o LEAVE vai só para ela;
            // caso contrário, vai para o chat público global.
            // Correct destination: if the user was in a room, LEAVE goes only there;
            // otherwise it goes to the global public chat.
            String destination = roomId != null ? "/topic/sala/" + roomId : "/topic/public";

            messagingTemplate.convertAndSend(destination, chatMessage);

            // Remove da presença e faz broadcast da lista de online atualizada,
            // para o mesmo destino (sala ou público) — assim o contador cai na hora.
            // Removes from presence and broadcasts the updated online list to the
            // same destination (room or public) — so the counter drops immediately.
            String roomKey = chatRoomService.resolveKey(roomId);
            List<String> onlineUsers = chatRoomService.removeUser(roomKey, username);

            ChatMessage usersMessage = ChatMessage.builder()
                    .type(MessageType.USERS)
                    .onlineUsers(onlineUsers)
                    .timestamp(LocalDateTime.now())
                    .build();

            messagingTemplate.convertAndSend(destination, usersMessage);
        }
    }
}
