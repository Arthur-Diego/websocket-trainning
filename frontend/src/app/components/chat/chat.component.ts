import { CommonModule } from '@angular/common';
import {
  AfterViewChecked,
  Component,
  ElementRef,
  OnDestroy,
  OnInit,
  ViewChild,
  inject
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Subject, takeUntil } from 'rxjs';
import { ChatMessage, MessageType } from '../../models/chat-message.model';
import { WebSocketService } from '../../services/websocket.service';

/**
 * Componente de Chat — camada de UI.
 * Responsabilidades:
 *  - Pedir o nome de usuário antes de conectar.
 *  - Mostrar a lista de mensagens em tempo real.
 *  - Enviar mensagens via WebSocketService.
 *
 * Chat Component — UI layer.
 * Responsibilities:
 *  - Ask for the username before connecting.
 *  - Display the list of messages in real time.
 *  - Send messages via WebSocketService.
 */
@Component({
  selector: 'app-chat',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './chat.component.html',
  styleUrls: ['./chat.component.css']
})
export class ChatComponent implements OnInit, OnDestroy, AfterViewChecked {

  // Referência ao container das mensagens para fazer auto-scroll.
  // Reference to the messages container to perform auto-scrolling.
  @ViewChild('messagesContainer') private messagesContainer!: ElementRef<HTMLDivElement>;

  // Injeção de dependência usando a função inject() (padrão moderno do Angular).
  // Dependency injection using the inject() function (modern Angular pattern).
  private readonly wsService = inject(WebSocketService);

  // Subject auxiliar para destruir todas as inscrições no ngOnDestroy
  // (padrão takeUntil — evita memory leaks).
  // Helper subject to tear down all subscriptions in ngOnDestroy
  // (takeUntil pattern — avoids memory leaks).
  private readonly destroy$ = new Subject<void>();

  // Estado do componente / Component state
  username = '';
  room = ''; // Sala opcional (vazio = chat público) / Optional room (empty = public chat)
  newMessage = '';
  isConnected = false;
  hasJoined = false;
  messages: ChatMessage[] = [];

  // Lista de usuários online (o contador é onlineUsers.length).
  // Online users list (the counter is onlineUsers.length).
  onlineUsers: string[] = [];

  // Quem está digitando agora (null = ninguém). É efêmero.
  // Who is typing right now (null = nobody). Ephemeral.
  typingUser: string | null = null;

  // Timer que limpa o "está digitando" se parar de chegar evento.
  // Timer that clears the "is typing" if events stop arriving.
  private typingClearTimer: ReturnType<typeof setTimeout> | null = null;

  // Throttle: instante do último evento de digitação enviado.
  // Throttle: timestamp of the last typing event we sent.
  private lastTypingSent = 0;

  // Expõe o enum para o template / Exposes the enum to the template
  readonly MessageType = MessageType;

  ngOnInit(): void {
    // Inscreve-se nas mensagens recebidas.
    // Subscribes to incoming messages.
    this.wsService
      .onMessage()
      .pipe(takeUntil(this.destroy$))
      .subscribe((message) => this.messages.push(message));

    // Inscreve-se nas mudanças de status da conexão.
    // Subscribes to connection status changes.
    this.wsService
      .onConnectionStatus()
      .pipe(takeUntil(this.destroy$))
      .subscribe((status) => (this.isConnected = status));

    // Inscreve-se na lista de usuários online.
    // Subscribes to the online users list.
    this.wsService
      .onOnlineUsers()
      .pipe(takeUntil(this.destroy$))
      .subscribe((users) => (this.onlineUsers = users));

    // Inscreve-se nos avisos de "está digitando".
    // Subscribes to the "is typing" notices.
    this.wsService
      .onTyping()
      .pipe(takeUntil(this.destroy$))
      .subscribe((user) => this.showTyping(user));
  }

  /**
   * Inicia o chat — só permite conectar com um nome válido.
   * Starts the chat — only allows connection with a valid name.
   */
  joinChat(): void {
    const name = this.username.trim();
    if (!name) {
      return;
    }
    this.hasJoined = true;
    // Passa a sala (se houver) — o service decide o destino global vs. por sala.
    // Passes the room (if any) — the service decides global vs. per-room destination.
    this.wsService.connect(name, this.room.trim());
  }

  /**
   * Envia a mensagem digitada e limpa o input.
   * Sends the typed message and clears the input.
   */
  sendMessage(): void {
    const content = this.newMessage.trim();
    if (!content || !this.isConnected) {
      return;
    }
    this.wsService.sendMessage(this.username, content);
    this.newMessage = '';
  }

  /**
   * Chamado a cada tecla no input de mensagem. Avisa o backend que estou
   * digitando, com throttle de 1s para não floodar a rede.
   *
   * Called on every keystroke in the message input. Notifies the backend that
   * I'm typing, throttled to 1s to avoid flooding the network.
   */
  onTyping(): void {
    if (!this.isConnected) {
      return;
    }
    const now = Date.now();
    if (now - this.lastTypingSent < 1000) {
      return;
    }
    this.lastTypingSent = now;
    this.wsService.sendTyping(this.username);
  }

  /**
   * Mostra "Fulano está digitando..." e agenda a limpeza após 2,5s sem novos
   * eventos. Ignora o próprio usuário (não faz sentido ver a si mesmo).
   *
   * Shows "X is typing..." and schedules clearing after 2.5s without new events.
   * Ignores the current user (no point in seeing yourself).
   */
  private showTyping(user: string): void {
    if (user === this.username) {
      return;
    }
    this.typingUser = user;
    if (this.typingClearTimer) {
      clearTimeout(this.typingClearTimer);
    }
    this.typingClearTimer = setTimeout(() => (this.typingUser = null), 2500);
  }

  /**
   * Sai do chat e fecha a conexão.
   * Leaves the chat and closes the connection.
   */
  leaveChat(): void {
    this.wsService.disconnect();
    this.hasJoined = false;
    this.messages = [];
    this.onlineUsers = [];
    this.typingUser = null;
  }

  /**
   * trackBy para o *ngFor — melhora performance ao evitar
   * re-renderização desnecessária de mensagens já exibidas.
   *
   * trackBy for *ngFor — improves performance by avoiding
   * unnecessary re-rendering of messages already displayed.
   */
  trackByIndex(index: number): number {
    return index;
  }

  /**
   * Faz scroll automático para o fim quando novas mensagens chegam.
   * Auto-scrolls to the bottom when new messages arrive.
   */
  ngAfterViewChecked(): void {
    if (this.messagesContainer) {
      const el = this.messagesContainer.nativeElement;
      el.scrollTop = el.scrollHeight;
    }
  }

  /**
   * Libera todas as inscrições reativas e fecha a conexão.
   * Releases all reactive subscriptions and closes the connection.
   */
  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
    this.wsService.disconnect();
  }
}
