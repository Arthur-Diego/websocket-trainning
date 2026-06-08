import { Injectable, OnDestroy } from '@angular/core';
import { Client, IMessage, StompSubscription } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { BehaviorSubject, Observable, Subject } from 'rxjs';
import { ChatMessage, MessageType } from '../models/chat-message.model';

/**
 * Service responsável por toda a comunicação WebSocket/STOMP.
 *
 * Por que isolar isso em um service?
 *  - Single Responsibility: o componente só cuida de UI; o service, da rede.
 *  - Reuso: qualquer componente pode injetar e usar.
 *  - Testabilidade: facilita criar mocks em testes unitários.
 *
 * Service responsible for all WebSocket/STOMP communication.
 *
 * Why isolate this in a service?
 *  - Single Responsibility: the component only handles UI; the service, the network.
 *  - Reusability: any component can inject and use it.
 *  - Testability: makes it easy to create mocks for unit tests.
 */
@Injectable({ providedIn: 'root' })
export class WebSocketService implements OnDestroy {

  // URL do endpoint STOMP exposto pelo backend (mesmo registrado em WebSocketConfig.java).
  // URL of the STOMP endpoint exposed by the backend (matches WebSocketConfig.java).
  private readonly WS_ENDPOINT = 'http://localhost:8080/ws';

  // Cliente STOMP da biblioteca @stomp/stompjs.
  // STOMP client from the @stomp/stompjs library.
  private stompClient: Client | null = null;

  // Guarda a assinatura ativa para conseguir cancelar depois.
  // Stores the active subscription so we can unsubscribe later.
  private subscription: StompSubscription | null = null;

  // Assinatura extra do tópico da SALA (quando o usuário entra em uma sala específica).
  // Extra subscription for the ROOM topic (when the user joins a specific room).
  private roomSubscription: StompSubscription | null = null;

  // Assinatura da fila por-usuário que recebe o histórico ao entrar.
  // Subscription to the per-user queue that receives the history on join.
  private historySubscription: StompSubscription | null = null;

  // Sala atual (null = chat público global). Define para qual destino as mensagens vão.
  // Current room (null = global public chat). Decides which destination messages go to.
  private currentRoom: string | null = null;

  // Subject que emite cada nova mensagem recebida ao(s) componente(s) inscrito(s).
  // Subject that emits each new received message to subscribed component(s).
  private messageSubject = new Subject<ChatMessage>();

  // Lista de usuários online (mantém o último valor para novos inscritos).
  // Online users list (keeps the latest value for new subscribers).
  private onlineUsersSubject = new BehaviorSubject<string[]>([]);

  // Emite o nome de quem está digitando (efêmero — sem guardar estado).
  // Emits the name of whoever is typing (ephemeral — keeps no state).
  private typingSubject = new Subject<string>();

  // BehaviorSubject mantém o último estado (conectado ou não) e o entrega
  // imediatamente a quem se inscrever — útil para refletir o status na UI.
  // BehaviorSubject keeps the latest state (connected or not) and emits it
  // immediately to new subscribers — useful for reflecting status in the UI.
  private connectionStatusSubject = new BehaviorSubject<boolean>(false);

  /**
   * Abre a conexão STOMP/WebSocket e envia a mensagem JOIN.
   *
   * @param username nome do usuário.
   * @param room (opcional) sala a entrar. Se informado, o chat fica isolado em
   *             "/topic/sala/{room}"; se omitido, usa o chat público global.
   *
   * Opens the STOMP/WebSocket connection and sends the JOIN message.
   *
   * @param username the user's name.
   * @param room (optional) room to join. If provided, chat is scoped to
   *             "/topic/sala/{room}"; if omitted, uses the global public chat.
   */
  connect(username: string, room?: string): void {
    // Evita conexões duplicadas se o usuário clicar em "conectar" várias vezes.
    // Prevents duplicate connections if the user clicks "connect" multiple times.
    if (this.stompClient?.active) {
      return;
    }

    // Normaliza a sala: string vazia vira null (= chat público).
    // Normalizes the room: empty string becomes null (= public chat).
    this.currentRoom = room?.trim() ? room.trim() : null;

    this.stompClient = new Client({
      // webSocketFactory permite usar SockJS (fallback para browsers antigos
      // e ambientes restritivos como alguns proxies corporativos).
      // webSocketFactory allows using SockJS (fallback for older browsers
      // and restrictive environments like some corporate proxies).
      webSocketFactory: () => new SockJS(this.WS_ENDPOINT),

      // Tempo de heartbeat (ping/pong) para detectar conexões mortas.
      // Heartbeat (ping/pong) interval to detect dead connections.
      heartbeatIncoming: 4000,
      heartbeatOutgoing: 4000,

      // Reconexão automática após 5s se a conexão cair.
      // Automatic reconnection after 5s if the connection drops.
      reconnectDelay: 5000,

      // Callback executado quando o STOMP termina o handshake com o broker.
      // Callback executed when STOMP completes the handshake with the broker.
      onConnect: () => {
        this.connectionStatusSubject.next(true);

        // Handler único reutilizado pela inscrição (público OU sala).
        // Roteia por tipo: USERS e TYPING vão para streams próprios; o resto
        // (CHAT/JOIN/LEAVE) vai para a lista de mensagens.
        //
        // Single handler reused by the subscription (public OR room).
        // Routes by type: USERS and TYPING go to their own streams; the rest
        // (CHAT/JOIN/LEAVE) goes to the messages list.
        const onStompMessage = (message: IMessage) => {
          const parsed: ChatMessage = JSON.parse(message.body);
          switch (parsed.type) {
            case MessageType.USERS:
              this.onlineUsersSubject.next(parsed.onlineUsers ?? []);
              break;
            case MessageType.TYPING:
              this.typingSubject.next(parsed.sender);
              break;
            default:
              this.messageSubject.next(parsed);
          }
        };

        // Histórico ao entrar: o backend envia as últimas mensagens SÓ para esta
        // sessão, na fila por-usuário "/user/queue/history" (um array de mensagens).
        // Inscrevemos ANTES de publicar o addUser para não perder o envio.
        //
        // History on join: the backend sends the latest messages ONLY to this
        // session, on the per-user queue "/user/queue/history" (an array of messages).
        // We subscribe BEFORE publishing addUser so we don't miss the delivery.
        this.historySubscription = this.stompClient!.subscribe(
          '/user/queue/history',
          (message: IMessage) => {
            const history: ChatMessage[] = JSON.parse(message.body);
            history.forEach((m) => this.messageSubject.next(m));
          }
        );

        if (this.currentRoom) {
          // SALA: isolamento total — escutamos APENAS o tópico da sala, onde o
          // backend publica CHAT (sendMessageToRoom), JOIN (addUserToRoom) e
          // LEAVE (WebSocketEventListener). Nada do /topic/public chega aqui.
          //
          // ROOM: full isolation — we listen ONLY to the room topic, where the
          // backend publishes CHAT (sendMessageToRoom), JOIN (addUserToRoom) and
          // LEAVE (WebSocketEventListener). Nothing from /topic/public arrives here.
          this.roomSubscription = this.stompClient!.subscribe(
            '/topic/sala/' + this.currentRoom,
            onStompMessage
          );

          // JOIN da sala — o backend também salva o roomId na sessão (p/ o LEAVE).
          // Room JOIN — the backend also stores the roomId in the session (for LEAVE).
          this.stompClient!.publish({
            destination: '/app/chat.addUser/' + this.currentRoom,
            body: JSON.stringify({ sender: username, type: MessageType.JOIN })
          });
        } else {
          // PÚBLICO: comportamento original — tudo trafega por /topic/public.
          // PUBLIC: original behavior — everything flows through /topic/public.
          this.subscription = this.stompClient!.subscribe('/topic/public', onStompMessage);

          this.stompClient!.publish({
            destination: '/app/chat.addUser',
            body: JSON.stringify({ sender: username, type: MessageType.JOIN })
          });
        }
      },

      // Erro do protocolo STOMP (ex.: destino inválido).
      // STOMP protocol error (e.g., invalid destination).
      onStompError: (frame) => {
        console.error('Erro STOMP / STOMP error:', frame.headers['message'], frame.body);
        this.connectionStatusSubject.next(false);
      },

      // Conexão WebSocket fechada (queda de rede, servidor offline, etc.).
      // WebSocket connection closed (network drop, server offline, etc.).
      onWebSocketClose: () => {
        this.connectionStatusSubject.next(false);
      }
    });

    // Inicia a conexão de fato.
    // Actually starts the connection.
    this.stompClient.activate();
  }

  /**
   * Envia uma mensagem de chat para o backend.
   * O backend irá processar e fazer broadcast para todos os assinantes.
   *
   * Sends a chat message to the backend.
   * The backend will process and broadcast it to all subscribers.
   */
  sendMessage(sender: string, content: string): void {
    if (!this.stompClient?.connected) {
      console.warn('STOMP não conectado / STOMP not connected');
      return;
    }

    const message: ChatMessage = {
      sender,
      content,
      type: MessageType.CHAT
    };

    // Destino dinâmico:
    // - Com sala  → "/app/chat.sendMessage/{room}"  (método sendMessageToRoom)
    // - Sem sala  → "/app/chat.sendMessage"         (método sendMessage global)
    //
    // Dynamic destination:
    // - With room → "/app/chat.sendMessage/{room}"  (sendMessageToRoom method)
    // - No room   → "/app/chat.sendMessage"         (global sendMessage method)
    const destination = this.currentRoom
      ? '/app/chat.sendMessage/' + this.currentRoom
      : '/app/chat.sendMessage';

    this.stompClient.publish({
      destination,
      body: JSON.stringify(message)
    });
  }

  /**
   * Avisa o backend que este usuário está digitando.
   * O backend faz broadcast (efêmero) para os demais participantes.
   *
   * Tells the backend this user is typing.
   * The backend broadcasts it (ephemeral) to the other participants.
   */
  sendTyping(sender: string): void {
    if (!this.stompClient?.connected) {
      return;
    }

    // Mesmo padrão de destino dinâmico do sendMessage.
    // Same dynamic-destination pattern as sendMessage.
    const destination = this.currentRoom
      ? '/app/chat.typing/' + this.currentRoom
      : '/app/chat.typing';

    this.stompClient.publish({
      destination,
      body: JSON.stringify({ sender, type: MessageType.TYPING })
    });
  }

  /**
   * Encerra a conexão WebSocket de forma limpa.
   * Closes the WebSocket connection cleanly.
   */
  disconnect(): void {
    this.subscription?.unsubscribe();
    this.subscription = null;

    // Cancela também a assinatura da sala, se existir.
    // Also cancels the room subscription, if any.
    this.roomSubscription?.unsubscribe();
    this.roomSubscription = null;

    // Cancela a assinatura do histórico.
    // Cancels the history subscription.
    this.historySubscription?.unsubscribe();
    this.historySubscription = null;

    this.currentRoom = null;

    if (this.stompClient?.active) {
      this.stompClient.deactivate();
    }
    this.connectionStatusSubject.next(false);

    // Limpa a lista de online ao sair.
    // Clears the online list on leave.
    this.onlineUsersSubject.next([]);
  }

  /**
   * Observable das mensagens recebidas — o componente se inscreve aqui.
   * Observable of received messages — the component subscribes here.
   */
  onMessage(): Observable<ChatMessage> {
    return this.messageSubject.asObservable();
  }

  /**
   * Observable do estado da conexão (true = conectado).
   * Observable of the connection state (true = connected).
   */
  onConnectionStatus(): Observable<boolean> {
    return this.connectionStatusSubject.asObservable();
  }

  /**
   * Observable da lista de usuários online (também serve de contador: .length).
   * Observable of the online users list (also works as a counter: .length).
   */
  onOnlineUsers(): Observable<string[]> {
    return this.onlineUsersSubject.asObservable();
  }

  /**
   * Observable de "está digitando" — emite o nome de quem digitou.
   * Observable of "is typing" — emits the name of whoever typed.
   */
  onTyping(): Observable<string> {
    return this.typingSubject.asObservable();
  }

  /**
   * Hook do Angular: garante que recursos sejam liberados se o service for destruído.
   * Como ele é providedIn: 'root', isso só ocorre ao encerrar a app, mas é boa prática.
   *
   * Angular hook: ensures resources are released if the service is destroyed.
   * Since it is providedIn: 'root', this only happens when the app shuts down,
   * but it is good practice.
   */
  ngOnDestroy(): void {
    this.disconnect();
    this.messageSubject.complete();
    this.connectionStatusSubject.complete();
    this.onlineUsersSubject.complete();
    this.typingSubject.complete();
  }
}
