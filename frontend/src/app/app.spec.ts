import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { App } from './app';
import { Raffle, RaffleApiService } from './raffle-api.service';

describe('App', () => {
  const clientSession = {
    userId: 7,
    fullName: 'Camila Cliente',
    email: 'camila@example.com',
    roles: ['CLIENT'],
  };
  const raffle: Raffle = {
    id: 12,
    name: 'Sorteo de prueba',
    description: 'Un gran premio',
    ticketStartNumber: 0,
    ticketEndNumber: 999,
    ticketPrice: 10000,
    maxTicketsPerOrder: 5,
    currency: 'COP',
    salesStartAt: null,
    salesEndAt: null,
    availableTickets: 1000,
    soldTickets: 0,
    ownerFullName: 'Winticket',
    prizeImageUrl: null,
  };
  const apiMock = {
    listRaffles: () => Promise.resolve([raffle]),
    getCurrentUser: () => Promise.reject({ status: 401 }),
    getGoogleLoginStatus: () => Promise.resolve({ enabled: true }),
    login: () => Promise.resolve(clientSession),
    logout: () => Promise.resolve(),
    listClientOrders: () => Promise.resolve({
      content: [],
      number: 0,
      totalPages: 0,
      totalElements: 0,
    }),
    prepareCheckout: () => Promise.resolve({
      publicKey: 'pub_test',
      currency: 'COP',
      amountInCents: 10000,
      reference: 'TEST-ORDER',
      integritySignature: 'signature',
      expirationTime: '2030-01-01T00:00:00Z',
      redirectUrl: null,
      customerEmail: null,
      customerFullName: null,
    }),
    getRaffle: () => Promise.resolve(raffle),
    getAvailableTickets: () => Promise.resolve({
      raffleId: raffle.id,
      page: 0,
      pageSize: 50,
      totalElements: 1000,
      totalPages: 20,
      ticketNumbers: Array.from({ length: 50 }, (_, index) => index),
    }),
    findAvailableTicketPage: () => Promise.resolve({
      raffleId: raffle.id,
      page: 2,
      pageSize: 50,
      totalElements: 1000,
      totalPages: 20,
      ticketNumbers: Array.from({ length: 50 }, (_, index) => index + 100),
    }),
    getRandomAvailableTickets: (id: number, count: number) => Promise.resolve(
      Array.from({ length: count }, (_, index) => index + 500),
    ),
    errorMessage: () => 'Error',
  };

  beforeEach(async () => {
    window.sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [{ provide: RaffleApiService, useValue: apiMock }],
    })
      .compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('should render the raffle landing page', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    await fixture.whenStable();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('.hero h1')?.textContent).toContain('La suerte');
  });

  it('links to the draft terms without requiring acceptance to reserve', async () => {
    const scrollIntoView = HTMLElement.prototype.scrollIntoView;
    HTMLElement.prototype.scrollIntoView = () => {};
    try {
      const fixture = TestBed.createComponent(App);
      fixture.detectChanges();
      await fixture.whenStable();
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.footer-terms-link')?.getAttribute('href'))
        .toBe('/terminos.html');

      (fixture.nativeElement.querySelector('.card-button') as HTMLButtonElement).click();
      await fixture.whenStable();
      fixture.detectChanges();

      const form = fixture.nativeElement.querySelector('.buyer-form') as HTMLFormElement;
      expect(form.querySelector('.terms-link')?.getAttribute('href')).toBe('/terminos.html');
      expect(form.querySelector('input[type="checkbox"]')).toBeNull();
    } finally {
      HTMLElement.prototype.scrollIntoView = scrollIntoView;
    }
  });

  it.each([
    { sold: 0, end: 999, label: '0%', value: 0 },
    { sold: 200, end: 999, label: '20%', value: 20 },
    { sold: 1, end: 999999, label: '0,0001%', value: 0.0001 },
    { sold: 1000, end: 999, label: '100%', value: 100 },
  ])('shows the percentage of sold tickets', async ({ sold, end, label, value }) => {
    const listRaffles = vi.spyOn(apiMock, 'listRaffles').mockResolvedValueOnce([
      { ...raffle, ticketEndNumber: end, availableTickets: 700, soldTickets: sold },
    ]);
    try {
      const fixture = TestBed.createComponent(App);
      fixture.detectChanges();
      await fixture.whenStable();
      fixture.detectChanges();

      const progress = fixture.nativeElement.querySelector('.sales-progress progress') as HTMLProgressElement;
      expect(progress.value).toBe(value);
      expect(fixture.nativeElement.querySelector('.sales-progress-label')?.textContent).toContain(label);
    } finally {
      listRaffles.mockRestore();
    }
  });

  it('does not present unavailable sales data as zero sales', async () => {
    const listRaffles = vi.spyOn(apiMock, 'listRaffles').mockResolvedValueOnce([
      { ...raffle, soldTickets: undefined },
    ]);
    try {
      const fixture = TestBed.createComponent(App);
      fixture.detectChanges();
      await fixture.whenStable();
      fixture.detectChanges();

      expect(fixture.nativeElement.querySelector('.sales-progress progress')).toBeNull();
      expect(fixture.nativeElement.querySelector('.sales-progress-unavailable')?.textContent)
        .toContain('no disponible');
    } finally {
      listRaffles.mockRestore();
    }
  });

  it('should let a client sign in and open their account', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    await fixture.whenStable();

    (fixture.nativeElement.querySelector('.header-cta') as HTMLButtonElement).click();
    fixture.detectChanges();
    const email = fixture.nativeElement.querySelector('input[autocomplete="username"]') as HTMLInputElement;
    const password = fixture.nativeElement.querySelector('input[autocomplete="current-password"]') as HTMLInputElement;
    email.value = 'camila@example.com';
    email.dispatchEvent(new Event('input', { bubbles: true }));
    password.value = 'client-password';
    password.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    (fixture.nativeElement.querySelector('.login-submit') as HTMLButtonElement).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.account-heading')?.textContent).toContain('Camila');
    expect(fixture.nativeElement.querySelector('.account-orders-heading')?.textContent).toContain('Reservas de tus sorteos');
  });

  it('should send administrators to the management portal', async () => {
    const login = vi.spyOn(apiMock, 'login').mockResolvedValueOnce({
      ...clientSession,
      roles: ['ADMIN'],
    });
    const fixture = TestBed.createComponent(App);
    const redirect = vi.spyOn(
      fixture.componentInstance as unknown as { redirectToManagementPortal: () => void },
      'redirectToManagementPortal',
    ).mockImplementation(() => {});
    fixture.detectChanges();
    await fixture.whenStable();

    (fixture.nativeElement.querySelector('.header-cta') as HTMLButtonElement).click();
    fixture.detectChanges();
    const email = fixture.nativeElement.querySelector('input[autocomplete="username"]') as HTMLInputElement;
    const password = fixture.nativeElement.querySelector('input[autocomplete="current-password"]') as HTMLInputElement;
    email.value = 'admin@example.com';
    email.dispatchEvent(new Event('input', { bubbles: true }));
    password.value = 'admin-password';
    password.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    (fixture.nativeElement.querySelector('.login-submit') as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(redirect).toHaveBeenCalledOnce();
    expect(fixture.nativeElement.querySelector('.login-error')).toBeNull();
    login.mockRestore();
  });

  it('should show Google sign-in when it is enabled', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    await fixture.whenStable();

    (fixture.nativeElement.querySelector('.header-cta') as HTMLButtonElement).click();
    fixture.detectChanges();

    const googleLink = fixture.nativeElement.querySelector('.google-login-button') as HTMLAnchorElement;
    expect(googleLink?.getAttribute('href')).toBe('/oauth2/authorization/google');
  });

  it('should restore a confirmed reservation after a payment redirect', async () => {
    window.sessionStorage.setItem(
      'turifa-confirmed-reservation',
      JSON.stringify({
        raffle,
        reservation: {
          orderCode: 'TEST-ORDER',
          ticketNumbers: [27],
          totalAmount: 10000,
          currency: 'COP',
          expiresAt: '2030-01-01T00:00:00Z',
        },
      }),
    );
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.success-panel')?.textContent).toContain('RESERVA CONFIRMADA');
    expect(fixture.nativeElement.querySelector('.order-code')?.textContent).toContain('TEST-ORDER');
  });

  it('prevents the Wompi checkout form from navigating away', async () => {
    window.sessionStorage.setItem(
      'turifa-confirmed-reservation',
      JSON.stringify({
        raffle,
        reservation: {
          orderCode: 'TEST-ORDER',
          ticketNumbers: [27],
          totalAmount: 10000,
          currency: 'COP',
          expiresAt: '2030-01-01T00:00:00Z',
        },
      }),
    );
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const form = fixture.nativeElement.querySelector('.checkout-host form') as HTMLFormElement;
    const submit = new Event('submit', { bubbles: true, cancelable: true });
    expect(form.dispatchEvent(submit)).toBe(false);
    expect(submit.defaultPrevented).toBe(true);
  });

  it('should find a ticket number and show it on the matching page', async () => {
    const scrollIntoView = HTMLElement.prototype.scrollIntoView;
    HTMLElement.prototype.scrollIntoView = () => {};
    try {
      const fixture = TestBed.createComponent(App);
      fixture.detectChanges();
      await fixture.whenStable();
      fixture.detectChanges();
      (fixture.nativeElement.querySelector('.card-button') as HTMLButtonElement).click();
      await fixture.whenStable();
      fixture.detectChanges();

      const searchInput = fixture.nativeElement.querySelector('#ticket-number-search') as HTMLInputElement;
      searchInput.value = '123';
      searchInput.dispatchEvent(new Event('input', { bubbles: true }));
      fixture.detectChanges();
      (fixture.nativeElement.querySelector('.ticket-search-controls button') as HTMLButtonElement).click();
      await fixture.whenStable();
      fixture.detectChanges();

      expect(fixture.nativeElement.querySelector('.ticket-search-message')?.textContent).toContain('Encontramos el número 123');
      expect(fixture.nativeElement.querySelector('.ticket-number.search-match')?.textContent).toContain('123');

      (fixture.nativeElement.querySelector('.ticket-number.search-match') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.selected-ticket-chip')?.textContent).toContain('123');

      (fixture.nativeElement.querySelector('.selected-ticket-chip') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.selected-ticket-chip')).toBeNull();
    } finally {
      HTMLElement.prototype.scrollIntoView = scrollIntoView;
    }
  });

  it('selects a random package without reserving it', async () => {
    const getRaffle = vi.spyOn(apiMock, 'getRaffle').mockResolvedValueOnce({
      ...raffle,
      maxTicketsPerOrder: 50,
    });
    const scrollIntoView = HTMLElement.prototype.scrollIntoView;
    HTMLElement.prototype.scrollIntoView = () => {};
    try {
      const fixture = TestBed.createComponent(App);
      fixture.detectChanges();
      await fixture.whenStable();
      await (fixture.componentInstance as unknown as {
        openRaffle: (value: Raffle) => Promise<void>;
      }).openRaffle(raffle);
      fixture.detectChanges();

      const packageButton = Array.from(
        fixture.nativeElement.querySelectorAll('.ticket-package-actions button') as NodeListOf<HTMLButtonElement>,
      ).find(button => button.textContent?.includes('20 boletas'));
      packageButton?.click();
      await fixture.whenStable();
      fixture.detectChanges();

      expect(fixture.nativeElement.querySelector('.selected-ticket-count')?.textContent).toContain('20');
      expect(fixture.nativeElement.querySelectorAll('.selected-ticket-chip')).toHaveLength(20);
      expect(fixture.nativeElement.querySelector('.success-panel')).toBeNull();
    } finally {
      getRaffle.mockRestore();
      HTMLElement.prototype.scrollIntoView = scrollIntoView;
    }
  });

  it('highlights a selected ticket when it is searched', async () => {
    const scrollIntoView = HTMLElement.prototype.scrollIntoView;
    HTMLElement.prototype.scrollIntoView = () => {};
    try {
      const fixture = TestBed.createComponent(App);
      fixture.detectChanges();
      await fixture.whenStable();
      await (fixture.componentInstance as unknown as {
        openRaffle: (value: Raffle) => Promise<void>;
      }).openRaffle(raffle);
      (fixture.componentInstance as unknown as {
        selectedNumbers: { set: (values: number[]) => void };
      }).selectedNumbers.set([123]);
      fixture.detectChanges();

      const input = fixture.nativeElement.querySelector('#ticket-number-search') as HTMLInputElement;
      input.value = '123';
      input.dispatchEvent(new Event('input', { bubbles: true }));
      fixture.detectChanges();
      (fixture.nativeElement.querySelector('.ticket-search-controls button') as HTMLButtonElement).click();
      await fixture.whenStable();
      fixture.detectChanges();

      expect(fixture.nativeElement.querySelector('.ticket-search-message')?.textContent)
        .toContain('ya está seleccionado');
      expect(fixture.nativeElement.querySelector('.selected-ticket-chip.search-match')).not.toBeNull();
    } finally {
      HTMLElement.prototype.scrollIntoView = scrollIntoView;
    }
  });
});
