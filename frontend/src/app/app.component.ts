import { Component } from '@angular/core';
import { ChatComponent } from './components/chat/chat.component';

/**
 * Componente raiz da aplicação.
 * Apenas renderiza o componente de chat — em um projeto maior aqui ficariam
 * roteamento, header, menus etc.
 *
 * Root component of the application.
 * Simply renders the chat component — in a larger project this would host
 * routing, header, menus, etc.
 */
@Component({
  selector: 'app-root',
  standalone: true,
  imports: [ChatComponent],
  templateUrl: './app.component.html',
  styleUrls: ['./app.component.css']
})
export class AppComponent {}
