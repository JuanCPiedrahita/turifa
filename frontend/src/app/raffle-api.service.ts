import { HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export interface Raffle {
  id: number;
  name: string;
  description: string | null;
  ticketStartNumber: number;
  ticketEndNumber: number;
  ticketPrice: number;
  maxTicketsPerOrder: number;
  minimumTicketsPerOrder: number;
  ticketSalesMode?: 'BOTH' | 'PACKAGES' | 'INDIVIDUAL';
  currency: string;
  salesStartAt: string | null;
  salesEndAt: string | null;
  availableTickets: number;
  soldTickets?: number;
  ownerFullName: string | null;
  prizeImageUrl: string | null;
}

export interface AvailableTickets {
  raffleId: number;
  page: number;
  pageSize: number;
  totalElements: number;
  totalPages: number;
  ticketNumbers: number[];
}

export interface Reservation {
  orderCode: string;
  status: string;
  ticketNumbers: number[];
  totalAmount: number;
  currency: string;
  expiresAt: string;
}

export interface Checkout {
  publicKey: string;
  currency: string;
  amountInCents: number;
  reference: string;
  integritySignature: string;
  expirationTime: string;
  redirectUrl: string | null;
  customerEmail: string | null;
  customerFullName: string | null;
}

export interface PaymentStatus {
  orderStatus: string;
  paymentStatus: string | null;
  reservationExpiresAt: string | null;
}

export interface UserSession {
  userId: number;
  fullName: string;
  email: string;
  roles: string[];
}

export interface ClientOrder {
  id: number;
  orderCode: string;
  raffleName: string;
  ticketEndNumber: number;
  ticketNumbers: number[];
  status: string;
  totalAmount: number;
  currency: string;
  createdAt: string;
  reservationExpiresAt: string | null;
  paidAt: string | null;
  paymentStatus: string | null;
}

export interface ClientOrdersPage {
  content: ClientOrder[];
  number: number;
  totalPages: number;
  totalElements: number;
}

export interface ReservationRequest {
  buyer: {
    fullName: string;
    phone: string;
    email: string | null;
    documentType: null;
    documentNumber: null;
  };
  ticketNumbers: number[];
}

interface CsrfToken {
  headerName: string;
  token: string;
}

interface GoogleLoginStatus {
  enabled: boolean;
}

@Injectable({ providedIn: 'root' })
export class RaffleApiService {
  private readonly http = inject(HttpClient);

  getCurrentUser(): Promise<UserSession> {
    return firstValueFrom(this.http.get<UserSession>('/api/auth/me'));
  }

  getGoogleLoginStatus(): Promise<GoogleLoginStatus> {
    return firstValueFrom(this.http.get<GoogleLoginStatus>('/api/auth/google/enabled'));
  }

  async login(email: string, password: string): Promise<UserSession> {
    const csrf = await firstValueFrom(this.http.get<CsrfToken>('/api/csrf'));
    return firstValueFrom(
      this.http.post<UserSession>(
        '/api/auth/login',
        { email, password },
        { headers: new HttpHeaders({ [csrf.headerName]: csrf.token }) },
      ),
    );
  }

  async requestPasswordReset(email: string): Promise<void> {
    const csrf = await firstValueFrom(this.http.get<CsrfToken>('/api/csrf'));
    await firstValueFrom(
      this.http.post<void>(
        '/api/auth/password-reset/request',
        { email },
        { headers: new HttpHeaders({ [csrf.headerName]: csrf.token }) },
      ),
    );
  }

  async resetPassword(token: string, password: string): Promise<void> {
    const csrf = await firstValueFrom(this.http.get<CsrfToken>('/api/csrf'));
    await firstValueFrom(
      this.http.post<void>(
        '/api/auth/password-reset/confirm',
        { token, password },
        { headers: new HttpHeaders({ [csrf.headerName]: csrf.token }) },
      ),
    );
  }

  async logout(): Promise<void> {
    const csrf = await firstValueFrom(this.http.get<CsrfToken>('/api/csrf'));
    await firstValueFrom(
      this.http.post<void>('/api/auth/logout', null, {
        headers: new HttpHeaders({ [csrf.headerName]: csrf.token }),
      }),
    );
  }

  listClientOrders(page: number): Promise<ClientOrdersPage> {
    return firstValueFrom(
      this.http.get<ClientOrdersPage>('/api/client/orders', {
        params: { page, size: 10 },
      }),
    );
  }

  listRaffles(): Promise<Raffle[]> {
    return firstValueFrom(this.http.get<Raffle[]>('/api/raffles'));
  }

  getRaffle(id: number): Promise<Raffle> {
    return firstValueFrom(this.http.get<Raffle>(`/api/raffles/${id}`));
  }

  getAvailableTickets(id: number, page: number): Promise<AvailableTickets> {
    return firstValueFrom(
      this.http.get<AvailableTickets>(`/api/raffles/${id}/tickets`, {
        params: { page, size: 50 },
      }),
    );
  }

  findAvailableTicketPage(id: number, ticketNumber: number): Promise<AvailableTickets> {
    return firstValueFrom(
      this.http.get<AvailableTickets>(`/api/raffles/${id}/tickets`, {
        params: { ticketNumber, size: 50 },
      }),
    );
  }

  getRandomAvailableTickets(id: number, count: number): Promise<number[]> {
    return firstValueFrom(
      this.http.get<number[]>(`/api/raffles/${id}/tickets/random`, {
        params: { count },
      }),
    );
  }

  async reserveTickets(id: number, request: ReservationRequest): Promise<Reservation> {
    const csrf = await firstValueFrom(this.http.get<CsrfToken>('/api/csrf'));
    return firstValueFrom(
      this.http.post<Reservation>(`/api/raffles/${id}/reservations`, request, {
        headers: new HttpHeaders({ [csrf.headerName]: csrf.token }),
      }),
    );
  }

  async prepareCheckout(orderCode: string): Promise<Checkout> {
    const csrf = await firstValueFrom(this.http.get<CsrfToken>('/api/csrf'));
    return firstValueFrom(
      this.http.post<Checkout>(
        `/api/payments/wompi/orders/${encodeURIComponent(orderCode)}/checkout`,
        null,
        { headers: new HttpHeaders({ [csrf.headerName]: csrf.token }) },
      ),
    );
  }

  getPaymentStatus(orderCode: string): Promise<PaymentStatus> {
    return firstValueFrom(
      this.http.get<PaymentStatus>(
        `/api/payments/wompi/orders/${encodeURIComponent(orderCode)}/status`,
      ),
    );
  }

  errorMessage(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      const body = error.error as { detail?: string; message?: string } | string | null;
      if (body && typeof body === 'object' && (body.detail || body.message)) {
        return body.detail || body.message || 'Ocurrió un error inesperado.';
      }
      if (typeof body === 'string' && body.trim()) {
        return body;
      }
      return error.status === 0
        ? 'No pudimos conectar con Winticket. Comprueba que el servidor esté disponible.'
        : `No pudimos completar la solicitud (${error.status}).`;
    }
    return 'Ocurrió un error inesperado. Inténtalo de nuevo.';
  }
}
