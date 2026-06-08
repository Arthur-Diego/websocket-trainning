# Fluxo de Dados e Mensagens — Backend ↔ Frontend

Este documento explica, do início ao fim, como os dados e as mensagens trafegam
neste projeto de chat em tempo real, conectando o **backend Spring Boot (STOMP/WebSocket)**
ao **frontend Angular (@stomp/stompjs + SockJS)**.

---

## 1. Visão geral da arquitetura

```
┌─────────────────────────────┐                       ┌──────────────────────────────┐
│        FRONTEND (Angular)    │                       │      BACKEND (Spring Boot)    │
│                              │                       │                               │
│  ChatComponent (UI)          │                       │  ChatController               │
│        │                     │                       │   @MessageMapping             │
│        ▼                     │   WebSocket + STOMP    │        │                      │
│  WebSocketService            │ ◄───────────────────► │        ▼                      │
│   (@stomp/stompjs + SockJS)  │   ws://localhost:8080  │  Simple Broker (in-memory)    │
│                              │        /ws             │   /topic  +  /app             │
└─────────────────────────────┘                       │        │                      │
                                                       │        ▼                      │
                                                       │  WebSocketEventListener       │
                                                       │  (connect / disconnect)       │
                                                       └──────────────────────────────┘
```

**Protocolo**: WebSocket como transporte, **STOMP** (Simple Text Oriented Messaging
Protocol) como camada de mensageria por cima, no modelo **publish/subscribe**.

**Prefixos de destino** (definidos em `WebSocketConfig.java`):

| Prefixo   | Direção            | Significado                                                        |
|-----------|--------------------|-------------------------------------------------------------------|
| `/app`    | Cliente → Servidor | Mensagens roteadas para métodos `@MessageMapping` do Controller.  |
| `/topic`  | Servidor → Clientes| Broker faz *broadcast* para todos os assinantes (pub/sub).        |

---

## 2. O contrato de dados (DTO compartilhado)

O mesmo "formato" de mensagem existe nos dois lados e é serializado como **JSON**.

**Backend** — `ChatMessage.java`:

```java
private MessageType type;       // CHAT, JOIN, LEAVE
private String content;         // texto da mensagem
private String sender;          // quem enviou
private LocalDateTime timestamp;// definido pelo servidor (fonte da verdade)
```

**Frontend** — `chat-message.model.ts`:

```ts
export interface ChatMessage {
  type: MessageType;     // 'CHAT' | 'JOIN' | 'LEAVE'
  content?: string;
  sender: string;
  timestamp?: string;    // ISO-8601 recebido do backend
}
```

> O enum `MessageType` é espelhado nos dois lados com **os mesmos nomes**
> (`CHAT`, `JOIN`, `LEAVE`) para que a (de)serialização JSON funcione sem mapeamentos.
> O `timestamp` é serializado em ISO-8601 graças a
> `spring.jackson.serialization.write-dates-as-timestamps=false`.

---

## 3. Fase A — Estabelecendo a conexão (handshake)

1. **Usuário digita o nome** na tela de login (`chat.component.html`) e clica em
   *Entrar*. Isso chama `joinChat()` no `ChatComponent`, que marca `hasJoined = true`
   e invoca `wsService.connect(name)`.

2. **`WebSocketService.connect()`** cria um `Client` STOMP apontando para
   `http://localhost:8080/ws` via `SockJS`:
   - `heartbeatIncoming/Outgoing: 4000` → ping/pong para detectar conexões mortas.
   - `reconnectDelay: 5000` → reconexão automática se a conexão cair.
   - `stompClient.activate()` inicia o handshake.

3. **No backend**, o endpoint `/ws` foi registrado em `WebSocketConfig.registerStompEndpoints()`
   com `setAllowedOriginPatterns("*")` (CORS liberado para o Angular) e `withSockJS()`
   (fallback para navegadores/ambientes sem WebSocket nativo).

4. Quando o handshake STOMP termina, dispara:
   - **No backend**: `WebSocketEventListener.handleWebSocketConnectListener()`
     (`SessionConnectedEvent`) → apenas registra um log.
   - **No frontend**: o callback `onConnect` do `Client`.

---

## 4. Fase B — Inscrição e entrada na sala (JOIN)

Dentro do `onConnect` (frontend), duas coisas acontecem **em sequência**:

1. **Inscrição no tópico público**:
   ```ts
   this.subscription = this.stompClient.subscribe('/topic/public', (message) => {
     const parsed: ChatMessage = JSON.parse(message.body);
     this.messageSubject.next(parsed);
   });
   ```
   A partir daqui, qualquer mensagem publicada pelo servidor em `/topic/public`
   chega neste callback, é convertida de JSON para `ChatMessage` e empurrada
   para o `messageSubject` (RxJS).

2. **Publicação do JOIN**:
   ```ts
   this.stompClient.publish({
     destination: '/app/chat.addUser',
     body: JSON.stringify({ sender: username, type: MessageType.JOIN })
   });
   ```

3. **No backend**, `/app/chat.addUser` é roteado para
   `ChatController.addUser(@Payload ChatMessage, SimpMessageHeaderAccessor)`:
   - Salva o `username` nos **session attributes** da sessão STOMP
     (`headerAccessor.getSessionAttributes().put("username", ...)`).
     Isso é essencial para identificar quem saiu depois (ver Fase E).
   - Define o `timestamp` no servidor.
   - O `@SendTo("/topic/public")` faz o **broadcast** do `ChatMessage` (tipo JOIN)
     de volta para **todos** os assinantes — inclusive quem acabou de entrar.

4. Todos os clientes recebem a mensagem JOIN e a UI renderiza
   *"Fulano entrou no chat"* (mensagem de sistema).

---

## 5. Fase C — Enviando uma mensagem de chat (CHAT)

```
Usuário digita → ChatComponent.sendMessage()
   → WebSocketService.sendMessage(sender, content)
      → publish em /app/chat.sendMessage  ───────────►  ChatController.sendMessage()
                                                            • seta timestamp (servidor)
                                                            • @SendTo("/topic/public")
   UI ◄── messageSubject ◄── subscribe(/topic/public) ◄──── broadcast do broker
```

Passo a passo:

1. **`ChatComponent.sendMessage()`** valida que há conteúdo e que `isConnected`,
   depois chama `wsService.sendMessage(this.username, content)` e limpa o input.

2. **`WebSocketService.sendMessage()`** monta um `ChatMessage` com `type: CHAT`
   e publica em `/app/chat.sendMessage` como JSON.

3. **`ChatController.sendMessage()`** recebe o payload, define o `timestamp`
   (fonte única da verdade no servidor) e o `@SendTo("/topic/public")` reenvia
   a mensagem para **todos** os assinantes.

4. **Todos os clientes** (inclusive o remetente) recebem a mensagem pelo
   `subscribe('/topic/public', ...)`, fazem `JSON.parse` e emitem no `messageSubject`.

> **Importante**: o remetente *não* exibe a própria mensagem localmente na hora de
> enviar. Ele só a exibe quando ela **volta** do servidor via broadcast. Isso garante
> ordem e timestamp consistentes para todos.

---

## 6. Fase D — Da rede até a tela (camada reativa do Angular)

O frontend usa **RxJS** para desacoplar rede e UI:

1. **`WebSocketService`** expõe dois observables:
   - `onMessage(): Observable<ChatMessage>` → vem do `messageSubject` (`Subject`).
   - `onConnectionStatus(): Observable<boolean>` → vem do `connectionStatusSubject`
     (`BehaviorSubject`, que guarda e entrega o último estado a novos inscritos).

2. **`ChatComponent.ngOnInit()`** se inscreve em ambos (com `takeUntil(destroy$)`
   para evitar *memory leaks*):
   ```ts
   this.wsService.onMessage()
     .pipe(takeUntil(this.destroy$))
     .subscribe((message) => this.messages.push(message));

   this.wsService.onConnectionStatus()
     .pipe(takeUntil(this.destroy$))
     .subscribe((status) => this.isConnected = status);
   ```

3. **O template (`chat.component.html`)** renderiza `messages` com `*ngFor`:
   - `msg.type !== CHAT` → renderiza mensagem de sistema (*entrou/saiu do chat*).
   - `msg.type === CHAT` → renderiza o balão; `[class.own]="msg.sender === username"`
     destaca as próprias mensagens; o `timestamp` é formatado com `| date:'HH:mm'`.

4. **`ngAfterViewChecked()`** faz auto-scroll para a última mensagem.

O status da conexão (`isConnected`) controla o indicador *Online/Offline* no header
e habilita/desabilita os botões de envio.

---

## 7. Fase E — Saída do usuário (LEAVE)

Existem dois caminhos de saída:

### Saída explícita (botão *Sair*)
- `ChatComponent.leaveChat()` → `wsService.disconnect()` → `subscription.unsubscribe()`
  e `stompClient.deactivate()`. Isso encerra a sessão STOMP/WebSocket.

### Saída implícita (fechou o navegador, caiu a rede, matou o processo)
- O cliente **não** consegue enviar LEAVE de forma confiável nesses casos.
- Por isso o **servidor** assume essa responsabilidade:
  `WebSocketEventListener.handleWebSocketDisconnectListener()` escuta o
  `SessionDisconnectEvent`, recupera o `username` salvo nos session attributes
  (na Fase B), monta um `ChatMessage` do tipo **LEAVE** e o publica manualmente:
  ```java
  messagingTemplate.convertAndSend("/topic/public", chatMessage);
  ```
- Todos os clientes restantes recebem o LEAVE e a UI mostra *"Fulano saiu do chat"*.

> Esse é o motivo de o `username` ser guardado na sessão durante o JOIN:
> é a única forma de o servidor saber **quem** desconectou no momento da queda.

---

## 8. Resumo dos destinos STOMP

| Destino                    | Quem usa            | Método/Handler                          | Resultado                          |
|----------------------------|---------------------|------------------------------------------|------------------------------------|
| `/app/chat.addUser`        | Cliente publica     | `ChatController.addUser()`              | Broadcast JOIN em `/topic/public`  |
| `/app/chat.sendMessage`    | Cliente publica     | `ChatController.sendMessage()`          | Broadcast CHAT em `/topic/public`  |
| `/topic/public`            | Cliente assina      | `subscribe('/topic/public', ...)`       | Recebe JOIN / CHAT / LEAVE         |
| `/topic/public` (LEAVE)    | Servidor publica    | `WebSocketEventListener` (disconnect)   | Broadcast LEAVE em `/topic/public` |

---

## 9. Ciclo de vida completo (sequência)

```
1. Login        → joinChat()                → connect()         [Frontend]
2. Handshake    → SockJS/STOMP em /ws        → SessionConnected  [Backend log]
3. onConnect    → subscribe(/topic/public)                       [Frontend]
4. JOIN         → publish(/app/chat.addUser) → addUser()
                                              → @SendTo /topic/public → broadcast
5. Chat         → publish(/app/chat.sendMessage) → sendMessage()
                                              → @SendTo /topic/public → broadcast
6. Recebimento  → subscribe callback → messageSubject → ngOnInit → messages[] → template
7. Saída        → leaveChat()/desconexão     → SessionDisconnect → LEAVE broadcast
```

Em todos os passos de mensagem, o **servidor é a fonte da verdade** (define timestamp
e faz o fan-out), e o **frontend apenas publica e reage** ao que volta do tópico.
