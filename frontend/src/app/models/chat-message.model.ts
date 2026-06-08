/**
 * Tipos de mensagem — espelham o enum MessageType do backend Java.
 * Manter os mesmos nomes evita problemas na serialização JSON.
 *
 * Message types — mirror the Java backend's MessageType enum.
 * Keeping the same names avoids JSON serialization issues.
 */
export enum MessageType {
  CHAT = 'CHAT',
  JOIN = 'JOIN',
  LEAVE = 'LEAVE',
  TYPING = 'TYPING', // "Fulano está digitando..." / "X is typing..."
  USERS = 'USERS'    // Lista de usuários online / Online users list
}

/**
 * Interface que descreve a mensagem trafegada no WebSocket.
 * Reflete o DTO ChatMessage do backend.
 *
 * Interface describing the message exchanged over the WebSocket.
 * Mirrors the backend's ChatMessage DTO.
 */
export interface ChatMessage {
  type: MessageType;
  content?: string;
  sender: string;
  timestamp?: string;       // ISO-8601 enviado pelo backend / ISO-8601 sent by the backend
  onlineUsers?: string[];   // preenchido só em mensagens USERS / only set in USERS messages
}
