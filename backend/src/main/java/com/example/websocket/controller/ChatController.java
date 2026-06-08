package com.example.websocket.controller;

import com.example.websocket.model.ChatMessage;
import com.example.websocket.model.MessageType;
import com.example.websocket.service.ChatRoomService;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.handler.annotation.SendTo;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Controller responsável por receber e despachar mensagens via STOMP.
 *
 * Diferente de um @RestController (HTTP), aqui usamos @Controller com
 * @MessageMapping, que é o equivalente para o canal WebSocket/STOMP.
 *
 * Controller responsible for receiving and dispatching messages via STOMP.
 *
 * Unlike a @RestController (HTTP), here we use @Controller with
 * @MessageMapping, which is the WebSocket/STOMP equivalent.
 */
@Controller
public class ChatController {

    /**
     * Template do Spring para publicar mensagens em destinos DINÂMICOS.
     *  - @SendTo aceita apenas destino FIXO; para destinos variáveis (salas,
     *    filas por usuário) publicamos manualmente com convertAndSend(...).
     *
     * Spring template to publish messages to DYNAMIC destinations.
     *  - @SendTo only accepts a FIXED destination; for variable destinations
     *    (rooms, per-user queues) we publish manually with convertAndSend(...).
     */
    private final SimpMessagingTemplate messagingTemplate;

    // Estado em memória (presença + histórico), compartilhado com o listener.
    // In-memory state (presence + history), shared with the listener.
    private final ChatRoomService chatRoomService;

    // Injeção por construtor (padrão recomendado pelo Spring).
    // Constructor injection (Spring's recommended pattern).
    public ChatController(SimpMessagingTemplate messagingTemplate,
                          ChatRoomService chatRoomService) {
        this.messagingTemplate = messagingTemplate;
        this.chatRoomService = chatRoomService;
    }

    // ============================================================
    //  CHAT PÚBLICO (global) — destino fixo /topic/public
    //  PUBLIC CHAT (global) — fixed destination /topic/public
    // ============================================================

    /**
     * Recebe uma mensagem do chat público e faz broadcast em /topic/public.
     * Também guarda a mensagem no histórico (para quem entrar depois ver).
     *
     * Receives a public-chat message and broadcasts it to /topic/public.
     * Also stores the message in history (so future joiners can see it).
     */
    @MessageMapping("/chat.sendMessage")
    @SendTo("/topic/public")
    public ChatMessage sendMessage(@Payload ChatMessage chatMessage) {
        // Define o timestamp do lado do servidor — fonte única de verdade.
        // Sets the timestamp on the server side — single source of truth.
        chatMessage.setTimestamp(LocalDateTime.now());
        chatRoomService.addToHistory(ChatRoomService.PUBLIC_KEY, chatMessage);
        return chatMessage;
    }

    /**
     * Entrada de usuário no chat público. Além do JOIN (via @SendTo), agora:
     *  - registra o usuário na presença;
     *  - envia o histórico SÓ para quem entrou (fila por-usuário);
     *  - faz broadcast da lista de online atualizada.
     *
     * User joining the public chat. Besides the JOIN (via @SendTo), now it also:
     *  - registers the user in presence;
     *  - sends the history ONLY to the joiner (per-user queue);
     *  - broadcasts the updated online users list.
     */
    @MessageMapping("/chat.addUser")
    @SendTo("/topic/public")
    public ChatMessage addUser(@Payload ChatMessage chatMessage,
                               SimpMessageHeaderAccessor headerAccessor) {
        // Guarda o username na sessão STOMP do cliente (usado no disconnect).
        // Stores the username in the client's STOMP session (used on disconnect).
        if (headerAccessor.getSessionAttributes() != null) {
            headerAccessor.getSessionAttributes().put("username", chatMessage.getSender());
        }

        chatMessage.setTimestamp(LocalDateTime.now());

        // Presença + histórico só para quem entrou + lista de online para todos.
        // Presence + history only for the joiner + online list for everyone.
        chatRoomService.addUser(ChatRoomService.PUBLIC_KEY, chatMessage.getSender());
        sendHistoryToSession(headerAccessor.getSessionId(), ChatRoomService.PUBLIC_KEY);
        broadcastUsers(null);

        return chatMessage; // JOIN broadcast via @SendTo
    }

    /**
     * "Fulano está digitando..." no chat público.
     * Mensagem EFÊMERA: só faz broadcast, NÃO entra no histórico.
     *
     * "X is typing..." in the public chat.
     * EPHEMERAL message: only broadcast, NOT stored in history.
     */
    @MessageMapping("/chat.typing")
    public void typing(@Payload ChatMessage chatMessage) {
        broadcastTyping(null, chatMessage.getSender());
    }

    // ============================================================
    //  CHAT POR SALA — destino dinâmico /topic/sala/{roomId}
    //  ROOM CHAT — dynamic destination /topic/sala/{roomId}
    // ============================================================

    /**
     * Mensagem de chat de uma SALA específica (destino dinâmico).
     * Room-scoped chat message (dynamic destination).
     */
    @MessageMapping("/chat.sendMessage/{roomId}")
    public void sendMessageToRoom(@DestinationVariable String roomId,
                                  @Payload ChatMessage chatMessage) {
        chatMessage.setTimestamp(LocalDateTime.now());
        chatRoomService.addToHistory(chatRoomService.resolveKey(roomId), chatMessage);
        messagingTemplate.convertAndSend("/topic/sala/" + roomId, chatMessage);
    }

    /**
     * Entrada de usuário em uma SALA específica.
     *
     * Guarda username + roomId na sessão (para o LEAVE no disconnect), registra
     * a presença, envia o histórico da sala só para quem entrou e faz broadcast
     * do JOIN e da lista de online — tudo isolado em /topic/sala/{roomId}.
     *
     * User joining a specific ROOM.
     *
     * Stores username + roomId in the session (for the disconnect LEAVE), registers
     * presence, sends the room history only to the joiner, and broadcasts the JOIN
     * and the online users list — all scoped to /topic/sala/{roomId}.
     */
    @MessageMapping("/chat.addUser/{roomId}")
    public void addUserToRoom(@DestinationVariable String roomId,
                              @Payload ChatMessage chatMessage,
                              SimpMessageHeaderAccessor headerAccessor) {
        if (headerAccessor.getSessionAttributes() != null) {
            headerAccessor.getSessionAttributes().put("username", chatMessage.getSender());
            // Guarda a sala para o LEAVE no disconnect saber o destino correto.
            // Stores the room so the disconnect LEAVE knows the correct destination.
            headerAccessor.getSessionAttributes().put("roomId", roomId);
        }

        chatMessage.setTimestamp(LocalDateTime.now());

        String roomKey = chatRoomService.resolveKey(roomId);
        chatRoomService.addUser(roomKey, chatMessage.getSender());

        // Histórico só para quem entrou.
        // History only for the joiner.
        sendHistoryToSession(headerAccessor.getSessionId(), roomKey);
        // JOIN para a sala.
        // JOIN to the room.
        messagingTemplate.convertAndSend("/topic/sala/" + roomId, chatMessage);
        // Lista de online da sala.
        // Room's online users list.
        broadcastUsers(roomId);
    }

    /**
     * "Fulano está digitando..." em uma SALA específica (efêmera).
     * "X is typing..." in a specific ROOM (ephemeral).
     */
    @MessageMapping("/chat.typing/{roomId}")
    public void typingInRoom(@DestinationVariable String roomId,
                             @Payload ChatMessage chatMessage) {
        broadcastTyping(roomId, chatMessage.getSender());
    }

    // ============================================================
    //  Helpers internos / Internal helpers
    // ============================================================

    /**
     * Resolve o tópico de saída: público vs. sala.
     * Resolves the outgoing topic: public vs. room.
     */
    private String topicFor(String roomId) {
        return roomId == null ? "/topic/public" : "/topic/sala/" + roomId;
    }

    /**
     * Faz broadcast da lista de usuários online (mensagem do tipo USERS).
     * Broadcasts the online users list (USERS-type message).
     */
    private void broadcastUsers(String roomId) {
        String roomKey = chatRoomService.resolveKey(roomId);

        ChatMessage usersMessage = new ChatMessage();
        usersMessage.setType(MessageType.USERS);
        usersMessage.setOnlineUsers(chatRoomService.getUsers(roomKey));
        usersMessage.setTimestamp(LocalDateTime.now());

        messagingTemplate.convertAndSend(topicFor(roomId), usersMessage);
    }

    /**
     * Faz broadcast do "está digitando" (mensagem do tipo TYPING, efêmera).
     * Broadcasts the "is typing" notice (TYPING-type message, ephemeral).
     */
    private void broadcastTyping(String roomId, String sender) {
        ChatMessage typingMessage = new ChatMessage();
        typingMessage.setType(MessageType.TYPING);
        typingMessage.setSender(sender);

        messagingTemplate.convertAndSend(topicFor(roomId), typingMessage);
    }

    /**
     * Envia o histórico recente APENAS para a sessão que acabou de entrar.
     *
     * Como mandar para um único cliente sem autenticação (sem Principal)?
     *  - Usamos convertAndSendToUser com o próprio sessionId como "usuário".
     *  - Setamos o header de sessionId (setSessionId) para mirar exatamente
     *    aquela sessão WebSocket.
     *  - O cliente se inscreve em "/user/queue/history"; o Spring traduz isso
     *    para um destino único por sessão. Por isso habilitamos "/queue" no broker.
     *
     * Sends the recent history ONLY to the session that just joined.
     *
     * How to target a single client without authentication (no Principal)?
     *  - We use convertAndSendToUser with the sessionId itself as the "user".
     *  - We set the sessionId header (setSessionId) to target exactly that
     *    WebSocket session.
     *  - The client subscribes to "/user/queue/history"; Spring translates it
     *    to a per-session unique destination. That's why we enabled "/queue".
     */
    private void sendHistoryToSession(String sessionId, String roomKey) {
        List<ChatMessage> history = chatRoomService.getHistory(roomKey);
        if (sessionId == null || history.isEmpty()) {
            return;
        }

        SimpMessageHeaderAccessor headerAccessor =
                SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        headerAccessor.setSessionId(sessionId);
        headerAccessor.setLeaveMutable(true);

        messagingTemplate.convertAndSendToUser(
                sessionId,
                "/queue/history",
                history,
                headerAccessor.getMessageHeaders()
        );
    }
}
