package com.example.websocket.service;

import com.example.websocket.model.ChatMessage;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Estado EM MEMÓRIA do chat: quem está online e o histórico recente, por sala.
 *
 * Por que um service separado?
 *  - O controller e o listener precisam compartilhar o MESMO estado (presença/histórico).
 *  - Centralizar aqui evita duplicar a lógica e mantém o controller enxuto.
 *
 * ⚠️ Limitação proposital: tudo vive na memória de UMA instância. Se você rodar
 *    várias instâncias do backend, cada uma teria seu próprio estado. Para escalar,
 *    trocaríamos por Redis / banco / broker externo (níveis mais avançados).
 *
 * In-MEMORY chat state: who is online and the recent history, per room.
 *
 * Why a separate service?
 *  - The controller and the listener need to share the SAME state (presence/history).
 *  - Centralizing it here avoids duplicated logic and keeps the controller lean.
 *
 * ⚠️ Intentional limitation: everything lives in ONE instance's memory. If you run
 *    several backend instances, each would have its own state. To scale, we'd swap
 *    this for Redis / a database / an external broker (more advanced levels).
 */
@Service
public class ChatRoomService {

    // Quantas mensagens recentes guardamos por sala (para o histórico ao entrar).
    // How many recent messages we keep per room (for the "history on join").
    private static final int MAX_HISTORY = 50;

    // Chave usada para o chat público (quem não está em nenhuma sala nomeada).
    // Key used for the public chat (users not in any named room).
    public static final String PUBLIC_KEY = "public";

    // sala -> conjunto de usuários online. ConcurrentHashMap pois várias threads
    // (conexões) acessam ao mesmo tempo.
    // room -> set of online users. ConcurrentHashMap because several threads
    // (connections) access it concurrently.
    private final Map<String, Set<String>> usersByRoom = new ConcurrentHashMap<>();

    // sala -> fila das últimas mensagens (histórico limitado a MAX_HISTORY).
    // room -> queue of the latest messages (history capped at MAX_HISTORY).
    private final Map<String, Deque<ChatMessage>> historyByRoom = new ConcurrentHashMap<>();

    /**
     * Resolve a chave da sala: null/vazio vira a sala pública.
     * Resolves the room key: null/blank becomes the public room.
     */
    public String resolveKey(String roomId) {
        return (roomId == null || roomId.isBlank()) ? PUBLIC_KEY : roomId;
    }

    /**
     * Adiciona um usuário à sala e devolve a lista atualizada (ordenada).
     * Adds a user to the room and returns the updated (sorted) list.
     */
    public List<String> addUser(String roomKey, String username) {
        usersByRoom.computeIfAbsent(roomKey, k -> ConcurrentHashMap.newKeySet()).add(username);
        return getUsers(roomKey);
    }

    /**
     * Remove um usuário da sala e devolve a lista atualizada (ordenada).
     * Removes a user from the room and returns the updated (sorted) list.
     */
    public List<String> removeUser(String roomKey, String username) {
        Set<String> users = usersByRoom.get(roomKey);
        if (users != null) {
            users.remove(username);
        }
        return getUsers(roomKey);
    }

    /**
     * Lista (ordenada) dos usuários online de uma sala.
     * (Sorted) list of online users in a room.
     */
    public List<String> getUsers(String roomKey) {
        Set<String> users = usersByRoom.getOrDefault(roomKey, Collections.emptySet());
        // TreeSet só para ordenar alfabeticamente e deixar a UI estável.
        // TreeSet just to sort alphabetically and keep the UI stable.
        return new ArrayList<>(new TreeSet<>(users));
    }

    /**
     * Guarda uma mensagem no histórico da sala, respeitando o limite MAX_HISTORY.
     * Stores a message in the room's history, respecting the MAX_HISTORY cap.
     */
    public void addToHistory(String roomKey, ChatMessage message) {
        Deque<ChatMessage> history =
                historyByRoom.computeIfAbsent(roomKey, k -> new ConcurrentLinkedDeque<>());
        history.addLast(message);
        // Descarta as mais antigas se passar do limite.
        // Drops the oldest ones if we go over the cap.
        while (history.size() > MAX_HISTORY) {
            history.pollFirst();
        }
    }

    /**
     * Histórico recente da sala (cópia, do mais antigo para o mais novo).
     * Recent room history (a copy, from oldest to newest).
     */
    public List<ChatMessage> getHistory(String roomKey) {
        Deque<ChatMessage> history = historyByRoom.get(roomKey);
        return history == null ? Collections.emptyList() : new ArrayList<>(history);
    }
}
