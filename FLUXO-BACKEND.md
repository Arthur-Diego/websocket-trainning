# Fluxo do Backend — Árvore de Execução

Este documento mostra, em formato de **árvore (tree)**, cada ponto de entrada do
backend Spring Boot, **quando ele é chamado**, **o que o dispara** e **o que ele
produz**. A leitura é de cima para baixo seguindo o ciclo de vida real de uma sessão.

---

## 0. Inicialização da aplicação (bootstrap)

```
WebsocketDemoApplication.main()                          [DISPARO: start da JVM / java -jar]
│
├── SpringApplication.run(...)
│   │
│   ├── lê application.properties
│   │   ├── server.port=8080                             → Tomcat embarcado sobe na 8080
│   │   ├── spring.jackson...write-dates-as-timestamps=false → timestamps em ISO-8601
│   │   └── logging.level.* (INFO/DEBUG)                 → verbosidade dos logs
│   │
│   └── carrega @Configuration WebSocketConfig
│       │  [DISPARO: scan de componentes no boot]
│       │
│       ├── @EnableWebSocketMessageBroker                → ativa o broker STOMP
│       │
│       ├── configureMessageBroker(registry)
│       │   ├── enableSimpleBroker("/topic")             → destinos de broadcast (servidor→clientes)
│       │   └── setApplicationDestinationPrefixes("/app")→ destinos de entrada (cliente→@MessageMapping)
│       │
│       └── registerStompEndpoints(registry)
│           └── addEndpoint("/ws")                       → URL pública ws://localhost:8080/ws
│               ├── .setAllowedOriginPatterns("*")       → libera CORS p/ o Angular
│               └── .withSockJS()                        → fallback p/ browsers sem WebSocket
│
└── ESTADO FINAL: servidor pronto, ouvindo conexões STOMP em /ws
```

---

## 1. Cliente abre a conexão (handshake)

```
[DISPARO: frontend chama stompClient.activate() → abre SockJS em /ws]
│
└── Spring estabelece a sessão WebSocket/STOMP
    │
    └── EVENTO: SessionConnectedEvent
        │
        └── WebSocketEventListener.handleWebSocketConnectListener(event)   [@EventListener]
            └── log.info("Nova conexão WebSocket recebida")
                └── (não envia nada ao cliente — apenas auditoria/log)
```

---

## 2. Cliente entra na sala (JOIN)

```
[DISPARO: frontend publica em /app/chat.addUser  body={ sender, type: JOIN }]
│
└── roteamento STOMP: prefixo /app → @MessageMapping
    │
    └── ChatController.addUser(@Payload ChatMessage, SimpMessageHeaderAccessor)
        │  [@MessageMapping("/chat.addUser")]
        │
        ├── 1. headerAccessor.getSessionAttributes().put("username", sender)
        │       └── GUARDA o username na sessão STOMP
        │           (necessário p/ identificar quem caiu no disconnect — ver passo 4)
        │
        ├── 2. chatMessage.setTimestamp(LocalDateTime.now())
        │       └── servidor é a fonte da verdade do horário
        │
        └── 3. return chatMessage
                │
                └── @SendTo("/topic/public")
                    └── BROADCAST do JOIN para TODOS os assinantes
                        └── (inclusive quem acabou de entrar)
```

---

## 3. Cliente envia mensagem de chat (CHAT)

```
[DISPARO: frontend publica em /app/chat.sendMessage  body={ sender, content, type: CHAT }]
│
└── roteamento STOMP: prefixo /app → @MessageMapping
    │
    └── ChatController.sendMessage(@Payload ChatMessage)
        │  [@MessageMapping("/chat.sendMessage")]
        │
        ├── 1. chatMessage.setTimestamp(LocalDateTime.now())
        │       └── timestamp definido pelo servidor (ordem/horário consistente)
        │
        └── 2. return chatMessage
                │
                └── @SendTo("/topic/public")
                    └── BROADCAST do CHAT para TODOS os assinantes
                        └── (o próprio remetente só vê a msg quando ela VOLTA daqui)
```

---

## 4. Cliente sai / cai (LEAVE)

```
[DISPARO: sessão encerrada — botão Sair, fechou navegador, queda de rede, kill]
│
└── EVENTO: SessionDisconnectEvent
    │
    └── WebSocketEventListener.handleWebSocketDisconnectListener(event)   [@EventListener]
        │
        ├── 1. StompHeaderAccessor.wrap(event.getMessage())
        │       └── acessa os atributos da sessão que caiu
        │
        ├── 2. username = sessionAttributes.get("username")
        │       └── recupera o nome salvo lá no JOIN (passo 2)
        │
        └── 3. SE username != null:
            │
            ├── log.info("Usuário desconectado: {}", username)
            │
            ├── monta ChatMessage.builder()
            │       ├── .type(MessageType.LEAVE)
            │       ├── .sender(username)
            │       └── .timestamp(LocalDateTime.now())
            │
            └── messagingTemplate.convertAndSend("/topic/public", chatMessage)
                └── BROADCAST manual do LEAVE para TODOS os assinantes restantes
                    └── (o cliente que caiu NÃO precisa — e nem consegue — enviar isso)
```

> **Por que o servidor dispara o LEAVE?** Porque o cliente não consegue enviar uma
> mensagem de saída de forma confiável quando fecha o navegador ou perde a rede.
> O servidor escuta o `SessionDisconnectEvent` e garante a consistência do chat.

---

## 5. Mapa de roteamento (resumo)

```
Destinos de ENTRADA (cliente → servidor, prefixo /app)
│
├── /app/chat.addUser ─────► ChatController.addUser()      → @SendTo /topic/public (JOIN)
└── /app/chat.sendMessage ─► ChatController.sendMessage()  → @SendTo /topic/public (CHAT)

Eventos de SESSÃO (disparados pelo Spring, sem destino /app)
│
├── SessionConnectedEvent ──► handleWebSocketConnectListener()    → apenas log
└── SessionDisconnectEvent ─► handleWebSocketDisconnectListener() → convertAndSend /topic/public (LEAVE)

Destino de SAÍDA (servidor → clientes, prefixo /topic)
│
└── /topic/public ──► recebe JOIN, CHAT e LEAVE → broadcast a TODOS os assinantes
```

---

## 6. Quem gera cada tipo de mensagem

```
MessageType
│
├── JOIN  ── gerado por ──► ChatController.addUser()                  (resposta ao cliente)
├── CHAT  ── gerado por ──► ChatController.sendMessage()              (resposta ao cliente)
└── LEAVE ── gerado por ──► WebSocketEventListener (disconnect)       (iniciativa do servidor)
```

---

## 7. Árvore consolidada do ciclo de vida

```
Backend (Spring Boot + STOMP)
│
├── [BOOT] WebsocketDemoApplication.main()
│   └── WebSocketConfig → broker /topic + prefixo /app + endpoint /ws (SockJS)
│
├── [CONNECT] SessionConnectedEvent
│   └── WebSocketEventListener.handleWebSocketConnectListener() → log
│
├── [JOIN] /app/chat.addUser
│   └── ChatController.addUser()
│       ├── salva username na sessão
│       ├── seta timestamp
│       └── @SendTo /topic/public  ─► broadcast JOIN
│
├── [CHAT] /app/chat.sendMessage
│   └── ChatController.sendMessage()
│       ├── seta timestamp
│       └── @SendTo /topic/public  ─► broadcast CHAT
│
└── [DISCONNECT] SessionDisconnectEvent
    └── WebSocketEventListener.handleWebSocketDisconnectListener()
        ├── recupera username da sessão
        └── convertAndSend /topic/public  ─► broadcast LEAVE
```

**Princípio central**: o backend é a **fonte da verdade** — ele define o `timestamp`,
faz o *fan-out* (broadcast) de toda mensagem e assume a responsabilidade de notificar
a saída do usuário quando a sessão cai.
