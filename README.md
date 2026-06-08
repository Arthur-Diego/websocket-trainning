# WebSocket Demo — Spring Boot + Angular

Projeto de exemplo, didático e em nível profissional, que demonstra **comunicação em tempo real** entre cliente e servidor usando **WebSocket + STOMP**. O cenário é um chat público onde múltiplos usuários podem entrar, enviar mensagens e ver entradas/saídas em tempo real.

---

## 🧱 Stack

**Backend**
- Java 17
- Spring Boot 3.2.5
- Spring WebSocket (STOMP)
- Lombok
- Maven

**Frontend**
- Angular 17 (standalone components)
- TypeScript 5
- `@stomp/stompjs` 7.x
- `sockjs-client` (fallback)
- RxJS

---

## 🏗️ Arquitetura

```
Cliente Angular ────► SockJS ────► /ws (STOMP) ────► Spring Broker
        ▲                                                  │
        │                                                  ▼
        └────── broadcast em /topic/public ◄────── @SendTo
```

- O cliente publica em `/app/chat.sendMessage` ou `/app/chat.addUser`.
- O Spring roteia para os métodos `@MessageMapping` no `ChatController`.
- O retorno do método é distribuído (`@SendTo("/topic/public")`) para todos os clientes inscritos no tópico.
- O `WebSocketEventListener` captura desconexões e dispara mensagens de `LEAVE`.

---

## 📁 Estrutura do projeto

```
websocket-demo/
├── backend/
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/websocket/
│       │   ├── WebsocketDemoApplication.java   ← bootstrap Spring Boot
│       │   ├── config/WebSocketConfig.java     ← configuração STOMP
│       │   ├── controller/ChatController.java  ← endpoints de mensagem
│       │   ├── listener/WebSocketEventListener.java ← eventos de conexão
│       │   └── model/
│       │       ├── ChatMessage.java            ← DTO
│       │       └── MessageType.java            ← enum CHAT/JOIN/LEAVE
│       └── resources/application.properties
│
└── frontend/
    ├── package.json
    ├── angular.json
    └── src/app/
        ├── app.component.*                     ← componente raiz
        ├── models/chat-message.model.ts        ← DTO espelhado
        ├── services/websocket.service.ts       ← cliente STOMP
        └── components/chat/chat.component.*    ← UI do chat
```

---

## ✨ Características principais

- ✅ **STOMP sobre WebSocket** — padrão de mercado em projetos Spring.
- ✅ **Padrão Pub/Sub** com broker in-memory (`/topic/public`).
- ✅ **Fallback automático com SockJS** para ambientes restritivos.
- ✅ **Heartbeat (4s)** e **reconexão automática (5s)** no cliente.
- ✅ **Detecção de desconexão server-side** via `SessionDisconnectEvent`.
- ✅ **Separação de responsabilidades** (config, controller, listener, model).
- ✅ **Service Angular dedicado** ao WebSocket, com `Subject`/`BehaviorSubject` expondo streams reativos.
- ✅ **Padrão `takeUntil`** no componente para evitar memory leaks.
- ✅ **Comentários bilíngues (PT/EN)** em todos os arquivos.

---

## 🔑 Conceitos-chave para a entrevista

| Conceito | Onde aparece |
|---|---|
| `@EnableWebSocketMessageBroker` | `WebSocketConfig.java` |
| `MessageBrokerRegistry` (`/topic`, `/app`) | `WebSocketConfig.java` |
| `StompEndpointRegistry` + SockJS | `WebSocketConfig.java` |
| `@MessageMapping` + `@SendTo` | `ChatController.java` |
| `SimpMessageHeaderAccessor` (sessão STOMP) | `ChatController.java` |
| `SimpMessageSendingOperations` (envio manual) | `WebSocketEventListener.java` |
| `SessionConnectedEvent` / `SessionDisconnectEvent` | `WebSocketEventListener.java` |
| Cliente STOMP (`Client`, `activate`, `subscribe`, `publish`) | `websocket.service.ts` |
| Streams reativos (`Subject`, `BehaviorSubject`) | `websocket.service.ts` |

---

## ▶️ Como executar

### Pré-requisitos
- **JDK 17+**
- **Maven 3.8+**
- **Node.js 18+** e **npm**
- **Angular CLI** (opcional): `npm install -g @angular/cli`

### 1. Backend

```bash
cd backend
mvn spring-boot:run
```

A aplicação Spring sobe em `http://localhost:8080`. O endpoint WebSocket fica em `ws://localhost:8080/ws`.

### 2. Frontend

Em outro terminal:

```bash
cd frontend
npm install
npm start
```

O Angular sobe em `http://localhost:4200`. Abra essa URL no navegador.

### 3. Testando

1. Abra `http://localhost:4200` em **duas abas** diferentes do navegador.
2. Digite nomes diferentes em cada aba e clique em **Entrar no chat**.
3. Envie mensagens — elas aparecem **em tempo real** na outra aba.
4. Feche uma das abas e observe a mensagem de `LEAVE` na outra.

---

## 🧪 Como debugar

- **Logs do backend**: ative `logging.level.org.springframework.web.socket=DEBUG` em `application.properties` para ver cada frame STOMP.
- **DevTools do navegador**: aba **Network → WS** mostra os frames trafegados.
- **Erros de CORS**: confira `setAllowedOriginPatterns` em `WebSocketConfig`.

---

## 📚 Próximos passos sugeridos

- Trocar o broker in-memory por **RabbitMQ** ou **ActiveMQ** (`enableStompBrokerRelay`).
- Adicionar **autenticação** com Spring Security (`@PreAuthorize` em `@MessageMapping`).
- Criar **salas privadas** usando `@SendToUser` e o destino `/queue/{userId}`.
- Persistir o histórico em banco de dados (PostgreSQL, MongoDB).
- Implementar **testes** com `WebSocketStompClient`.

---

## 📝 Licença

Projeto de estudo — uso livre.
