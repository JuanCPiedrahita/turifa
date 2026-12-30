import { afterNextRender, Component, ElementRef, inject, Injector, isDevMode, OnInit, Renderer2, ViewChild, signal } from '@angular/core';
import { ReactiveFormsModule, FormBuilder, Validators } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Checkout, ClientOrder, PaymentStatus, Raffle, RaffleApiService, Reservation, UserSession } from './raffle-api.service';

@Component({
  imports: [ReactiveFormsModule],
  selector: 'app-root',
  templateUrl: './app.html',
})
export class App implements OnInit {
  private readonly confirmedReservationStorageKey = 'turifa-confirmed-reservation';
  private readonly api = inject(RaffleApiService);
  private readonly formBuilder = inject(FormBuilder);
  private readonly injector = inject(Injector);
  private readonly renderer = inject(Renderer2);

  @ViewChild('raffleDetail') private raffleDetail?: ElementRef<HTMLElement>;
  @ViewChild('ticketGrid') private ticketGrid?: ElementRef<HTMLElement>;
  @ViewChild('checkoutHost') private checkoutHost?: ElementRef<HTMLDivElement>;
  @ViewChild('purchaseForm') private buyerFormHost?: ElementRef<HTMLFormElement>;

  protected readonly raffles = signal<Raffle[]>([]);
  protected readonly loadingRaffles = signal(true);
  protected readonly raffleError = signal('');
  protected readonly activeRaffle = signal<Raffle | null>(null);
  protected readonly ticketNumbers = signal<number[]>([]);
  protected readonly selectedNumbers = signal<number[]>([]);
  protected readonly ticketPage = signal(0);
  protected readonly totalPages = signal(0);
  protected readonly totalAvailable = signal(0);
  protected readonly loadingTickets = signal(false);
  protected readonly selectingPackage = signal(false);
  protected readonly ticketPackages = [
    { size: 10, name: 'Inicial', message: 'Tu entrada al sorteo. Diez oportunidades para empezar a soñar.' },
    { size: 20, name: 'Fuerte', message: 'Duplica las oportunidades del paquete inicial.', recommended: true },
    { size: 50, name: 'VIP', message: 'La jugada con mayor número de oportunidades.' },
  ];
  protected readonly ticketError = signal('');
  protected readonly searchingTicket = signal(false);
  protected readonly ticketSearchMessage = signal('');
  protected readonly ticketSearchResult = signal<'success' | 'error' | ''>('');
  protected readonly ticketSearchMatch = signal<number | null>(null);
  private readonly favoriteNumber = signal<number | null>(null);
  protected readonly ticketSearchForm = this.formBuilder.group({
    ticketNumber: this.formBuilder.control<string | null>(null, [Validators.required]),
  });
  protected readonly reservationError = signal('');
  protected readonly reserving = signal(false);
  protected readonly reservation = signal<Reservation | null>(null);
  protected readonly checkoutError = signal('');
  protected readonly checkingPayment = signal(false);
  protected readonly paymentStatus = signal<PaymentStatus | null>(null);
  protected readonly user = signal<UserSession | null>(null);
  protected readonly accountOpen = signal(false);
  protected readonly accountLoading = signal(false);
  protected readonly accountError = signal('');
  protected readonly loginError = signal('');
  protected readonly loggingIn = signal(false);
  protected readonly passwordResetMode = signal<'request' | 'reset' | null>(null);
  protected readonly passwordResetToken = signal<string | null>(null);
  protected readonly passwordResetNotice = signal('');
  protected readonly passwordResetError = signal('');
  protected readonly requestingPasswordReset = signal(false);
  protected readonly resettingPassword = signal(false);
  protected readonly loggingOut = signal(false);
  protected readonly googleLoginEnabled = signal(false);
  protected readonly googleLoginStatusError = signal('');
  protected readonly clientOrders = signal<ClientOrder[]>([]);
  protected readonly ordersPage = signal(0);
  protected readonly ordersTotalPages = signal(0);
  protected readonly ordersLoading = signal(false);
  protected readonly loginForm = this.formBuilder.nonNullable.group({
    email: ['', [Validators.required, Validators.email, Validators.maxLength(254)]],
    password: ['', [Validators.required, Validators.maxLength(72)]],
  });
  protected readonly passwordResetRequestForm = this.formBuilder.nonNullable.group({
    email: ['', [Validators.required, Validators.email, Validators.maxLength(254)]],
  });
  protected readonly passwordResetForm = this.formBuilder.nonNullable.group({
    password: ['', [Validators.required, Validators.minLength(12), Validators.maxLength(72)]],
    confirmPassword: ['', [Validators.required, Validators.maxLength(72)]],
  });

  protected readonly buyerForm = this.formBuilder.nonNullable.group({
    fullName: ['', [Validators.required, Validators.maxLength(160)]],
    phone: ['', [Validators.required, Validators.maxLength(30)]],
    email: ['', [Validators.email, Validators.maxLength(254)]],
  });

  ngOnInit(): void {
    void this.loadRaffles();
    void this.restoreSession();
    this.restoreConfirmedReservation();
    void this.loadGoogleLoginStatus();
    if (new URLSearchParams(window.location.search).get('google_login') === 'failed') {
      this.accountOpen.set(true);
      this.loginError.set('No pudimos iniciar sesión con Google. Intenta nuevamente.');
    }
    const resetToken = new URLSearchParams(window.location.search).get('reset_token');
    if (resetToken) {
      this.passwordResetToken.set(resetToken);
      this.passwordResetMode.set('reset');
      this.accountOpen.set(true);
      const url = new URL(window.location.href);
      url.searchParams.delete('reset_token');
      window.history.replaceState({}, document.title, `${url.pathname}${url.search}${url.hash}`);
    }
  }

  protected async restoreSession(): Promise<void> {
    try {
      const currentUser = await this.api.getCurrentUser();
      if (this.hasManagementRole(currentUser) && this.passwordResetMode() !== 'reset') {
        this.redirectToManagementPortal();
      } else if (currentUser.roles.includes('CLIENT')) {
        this.user.set(currentUser);
        if (window.location.hash === '#admin') {
          this.accountOpen.set(true);
          await this.loadClientOrders(0);
        }
      }
    } catch (error) {
      if (!(error instanceof HttpErrorResponse && error.status === 401)) {
        this.accountError.set(this.api.errorMessage(error));
      }
    }
  }

  protected async loadGoogleLoginStatus(): Promise<void> {
    try {
      const status = await this.api.getGoogleLoginStatus();
      this.googleLoginEnabled.set(status.enabled);
    } catch (error) {
      this.googleLoginEnabled.set(false);
      this.googleLoginStatusError.set(this.api.errorMessage(error));
    }
  }

  protected async openAccount(): Promise<void> {
    this.accountOpen.set(true);
    this.loginError.set('');
    this.accountError.set('');
    if (this.user()) {
      await this.loadClientOrders(0);
    }
  }

  protected closeAccount(): void {
    if (this.loggingIn() || this.loggingOut()) return;
    this.accountOpen.set(false);
    this.loginError.set('');
  }

  protected async submitLogin(): Promise<void> {
    this.loginForm.markAllAsTouched();
    this.loginError.set('');
    if (this.loginForm.invalid || this.loggingIn()) return;

    this.loggingIn.set(true);
    const credentials = this.loginForm.getRawValue();
    try {
      const session = await this.api.login(credentials.email.trim(), credentials.password);
      if (this.hasManagementRole(session)) {
        this.redirectToManagementPortal();
        return;
      }
      if (!session.roles.includes('CLIENT')) {
        await this.api.logout();
        this.loginError.set('Esta cuenta no tiene acceso al portal de Winticket.');
        return;
      }
      this.user.set(session);
      this.loginForm.reset();
      await this.loadClientOrders(0);
    } catch (error) {
      this.loginError.set(this.api.errorMessage(error));
    } finally {
      this.loggingIn.set(false);
    }
  }

  protected beginPasswordResetRequest(): void {
    this.passwordResetRequestForm.controls.email.setValue(this.loginForm.controls.email.value);
    this.passwordResetMode.set('request');
    this.passwordResetNotice.set('');
    this.passwordResetError.set('');
  }

  protected cancelPasswordReset(): void {
    this.passwordResetMode.set(null);
    this.passwordResetToken.set(null);
    this.passwordResetNotice.set('');
    this.passwordResetError.set('');
    this.passwordResetForm.reset();
  }

  protected async submitPasswordResetRequest(): Promise<void> {
    this.passwordResetRequestForm.markAllAsTouched();
    this.passwordResetNotice.set('');
    this.passwordResetError.set('');
    if (this.passwordResetRequestForm.invalid || this.requestingPasswordReset()) return;

    this.requestingPasswordReset.set(true);
    try {
      await this.api.requestPasswordReset(this.passwordResetRequestForm.getRawValue().email.trim());
      this.passwordResetNotice.set(
        'Si existe una cuenta con ese correo, recibirás un enlace para recuperar tu contraseña.',
      );
    } catch (error) {
      this.passwordResetError.set(this.api.errorMessage(error));
    } finally {
      this.requestingPasswordReset.set(false);
    }
  }

  protected async submitPasswordReset(): Promise<void> {
    this.passwordResetForm.markAllAsTouched();
    this.passwordResetNotice.set('');
    this.passwordResetError.set('');
    if (this.passwordResetForm.invalid || this.resettingPassword()) return;

    const { password, confirmPassword } = this.passwordResetForm.getRawValue();
    if (password !== confirmPassword) {
      this.passwordResetError.set('Las contraseñas no coinciden.');
      return;
    }
    const token = this.passwordResetToken();
    if (!token) {
      this.passwordResetError.set('El enlace no es válido. Solicita uno nuevo.');
      return;
    }

    this.resettingPassword.set(true);
    try {
      await this.api.resetPassword(token, password);
      this.passwordResetNotice.set('Tu contraseña se actualizó. Ya puedes iniciar sesión.');
      this.passwordResetMode.set(null);
      this.passwordResetToken.set(null);
      this.passwordResetForm.reset();
    } catch (error) {
      this.passwordResetError.set(this.api.errorMessage(error));
    } finally {
      this.resettingPassword.set(false);
    }
  }

  private hasManagementRole(session: UserSession): boolean {
    return session.roles.some(role => role === 'ADMIN' || role === 'SELLER');
  }

  private redirectToManagementPortal(): void {
    // ng serve has no /admin/ copy of the portal; the local backend serves it.
    window.location.assign(isDevMode()
      ? `${window.location.protocol}//${window.location.hostname}:8080/index.html#admin`
      : '/admin/index.html#admin');
  }

  protected async logout(): Promise<void> {
    if (this.loggingOut()) return;
    this.loggingOut.set(true);
    this.accountError.set('');
    try {
      await this.api.logout();
      this.user.set(null);
      this.clientOrders.set([]);
      this.accountOpen.set(false);
    } catch (error) {
      this.accountError.set(this.api.errorMessage(error));
    } finally {
      this.loggingOut.set(false);
    }
  }

  protected async loadClientOrders(page: number): Promise<void> {
    this.ordersLoading.set(true);
    this.accountError.set('');
    try {
      const result = await this.api.listClientOrders(page);
      this.clientOrders.set(result.content);
      this.ordersPage.set(result.number);
      this.ordersTotalPages.set(result.totalPages);
    } catch (error) {
      this.accountError.set(this.api.errorMessage(error));
    } finally {
      this.ordersLoading.set(false);
    }
  }

  protected changeOrdersPage(direction: -1 | 1): void {
    const nextPage = this.ordersPage() + direction;
    if (nextPage < 0 || nextPage >= this.ordersTotalPages()) return;
    void this.loadClientOrders(nextPage);
  }

  protected async loadRaffles(): Promise<void> {
    this.loadingRaffles.set(true);
    this.raffleError.set('');
    try {
      this.raffles.set(await this.api.listRaffles());
    } catch (error) {
      this.raffleError.set(this.api.errorMessage(error));
    } finally {
      this.loadingRaffles.set(false);
    }
  }

  protected salesProgress(raffle: Raffle): number | null {
    const total = raffle.ticketEndNumber - raffle.ticketStartNumber + 1;
    const sold = raffle.soldTickets;
    if (!Number.isSafeInteger(total) || total <= 0 ||
        typeof sold !== 'number' || !Number.isSafeInteger(sold) || sold < 0 || sold > total) {
      return null;
    }
    return Math.round((sold / total) * 1_000_000) / 10_000;
  }

  protected ticketGridClass(raffle: Raffle): string {
    const digits = Math.max(
      1,
      String(Math.abs(raffle.ticketStartNumber)).length,
      String(Math.abs(raffle.ticketEndNumber)).length,
    );
    if (digits >= 6) return 'ticket-grid-long';
    if (digits >= 4) return 'ticket-grid-medium';
    return 'ticket-grid-short';
  }

  protected async openRaffle(raffle: Raffle): Promise<void> {
    this.activeRaffle.set(raffle);
    this.selectedNumbers.set([]);
    this.favoriteNumber.set(null);
    this.ticketPage.set(0);
    this.ticketSearchForm.reset();
    this.ticketSearchMessage.set('');
    this.ticketSearchResult.set('');
    this.ticketSearchMatch.set(null);
    this.reservation.set(null);
    this.reservationError.set('');
    try {
      this.activeRaffle.set(await this.api.getRaffle(raffle.id));
      await this.loadTicketPage();
      this.raffleDetail?.nativeElement.scrollIntoView({ behavior: 'smooth', block: 'start' });
    } catch (error) {
      this.ticketError.set(this.api.errorMessage(error));
    }
  }

  private restoreConfirmedReservation(): void {
    let storedState: string | null;
    try {
      storedState = window.sessionStorage.getItem(this.confirmedReservationStorageKey);
    } catch (error) {
      this.reservationError.set(this.storageErrorMessage(error));
      return;
    }
    if (!storedState) return;

    try {
      const state = JSON.parse(storedState) as { raffle?: Raffle; reservation?: Reservation };
      if (!state.raffle || !state.reservation || !state.reservation.orderCode) {
        throw new Error('La reserva guardada no contiene datos válidos.');
      }
      this.activeRaffle.set(state.raffle);
      this.reservation.set(state.reservation);
      afterNextRender(
        () => void this.loadCheckout(state.reservation!.orderCode),
        { injector: this.injector },
      );
    } catch (error) {
      this.clearConfirmedReservation();
      this.reservationError.set(error instanceof Error ? error.message : 'No pudimos restaurar la reserva.');
    }
  }

  private persistConfirmedReservation(raffle: Raffle, reservation: Reservation): void {
    try {
      window.sessionStorage.setItem(
        this.confirmedReservationStorageKey,
        JSON.stringify({ raffle, reservation }),
      );
    } catch (error) {
      this.checkoutError.set(this.storageErrorMessage(error));
    }
  }

  private clearConfirmedReservation(): void {
    try {
      window.sessionStorage.removeItem(this.confirmedReservationStorageKey);
    } catch (error) {
      this.reservationError.set(this.storageErrorMessage(error));
    }
  }

  private storageErrorMessage(error: unknown): string {
    return error instanceof DOMException
      ? 'No pudimos guardar la reserva en este navegador.'
      : 'No pudimos acceder a la reserva guardada.';
  }

  protected async loadTicketPage(): Promise<void> {
    const raffle = this.activeRaffle();
    if (!raffle) return;

    this.loadingTickets.set(true);
    this.ticketError.set('');
    try {
      const page = await this.api.getAvailableTickets(raffle.id, this.ticketPage());
      this.ticketNumbers.set(page.ticketNumbers);
      this.totalPages.set(page.totalPages);
      this.totalAvailable.set(page.totalElements);
    } catch (error) {
      this.ticketError.set(this.api.errorMessage(error));
    } finally {
      this.loadingTickets.set(false);
    }
  }

  protected async changeTicketPage(direction: -1 | 1): Promise<void> {
    const nextPage = this.ticketPage() + direction;
    if (nextPage < 0 || nextPage >= this.totalPages()) return;
    this.ticketPage.set(nextPage);
    await this.loadTicketPage();
  }

  protected async searchTicket(): Promise<void> {
    const raffle = this.activeRaffle();
    this.ticketSearchForm.markAllAsTouched();
    this.ticketSearchMessage.set('');
    this.ticketSearchResult.set('');
    this.ticketSearchMatch.set(null);
    if (!raffle || this.searchingTicket()) return;
    if (this.ticketSearchForm.invalid) {
      this.ticketSearchResult.set('error');
      this.ticketSearchMessage.set('Ingresa un número de boleta válido para buscar.');
      return;
    }

    const ticketNumber = Number(this.ticketSearchForm.controls.ticketNumber.value);
    if (ticketNumber < raffle.ticketStartNumber || ticketNumber > raffle.ticketEndNumber) {
      this.ticketSearchResult.set('error');
      this.ticketSearchMessage.set(
        `Ingresa un número entre ${this.formatTicketNumber(raffle.ticketStartNumber)} y ${this.formatTicketNumber(raffle.ticketEndNumber)}.`,
      );
      return;
    }

    this.searchingTicket.set(true);
    try {
      const page = await this.api.findAvailableTicketPage(raffle.id, ticketNumber);
      if (this.selectedNumbers().includes(ticketNumber)) {
        if (raffle.ticketSalesMode === 'PACKAGES') this.favoriteNumber.set(ticketNumber);
        this.ticketNumbers.set(page.ticketNumbers);
        this.totalPages.set(page.totalPages);
        this.totalAvailable.set(page.totalElements);
        this.ticketSearchMatch.set(ticketNumber);
        this.ticketSearchResult.set('success');
        this.ticketSearchMessage.set(
          `El número ${this.formatTicketNumber(ticketNumber)} ya está seleccionado.`,
        );
        return;
      }
      if (!page.ticketNumbers.includes(ticketNumber)) {
        this.ticketSearchResult.set('error');
        this.ticketSearchMessage.set(`El número ${this.formatTicketNumber(ticketNumber)} no está disponible.`);
        return;
      }

      this.ticketPage.set(page.page);
      this.ticketNumbers.set(page.ticketNumbers);
      this.totalPages.set(page.totalPages);
      this.totalAvailable.set(page.totalElements);
      this.ticketSearchMatch.set(ticketNumber);
      this.ticketSearchResult.set('success');
      if (raffle.ticketSalesMode === 'PACKAGES') {
        this.includeFavoriteNumber(ticketNumber);
        return;
      }
      this.ticketSearchMessage.set(
        `Encontramos el número ${this.formatTicketNumber(ticketNumber)}. Está resaltado en la lista.`,
      );
      afterNextRender(
        () => this.ticketGrid?.nativeElement.scrollIntoView({ behavior: 'smooth', block: 'center' }),
        { injector: this.injector },
      );
    } catch (error) {
      this.ticketSearchResult.set('error');
      this.ticketSearchMessage.set(this.api.errorMessage(error));
    } finally {
      this.searchingTicket.set(false);
    }
  }

  // Packages keep their size: the searched number replaces one of the current tickets.
  private includeFavoriteNumber(ticketNumber: number): void {
    const previous = this.favoriteNumber();
    const selected = this.selectedNumbers();
    this.favoriteNumber.set(ticketNumber);
    const formatted = this.formatTicketNumber(ticketNumber);
    if (!selected.length) {
      this.ticketSearchMessage.set(`El número ${formatted} está disponible. Elige un paquete para incluirlo.`);
      return;
    }
    const replaced = previous !== null && selected.includes(previous) ? previous : selected[selected.length - 1];
    this.selectedNumbers.set(selected.map((ticket) => (ticket === replaced ? ticketNumber : ticket)));
    this.ticketSearchMessage.set(`El número ${formatted} quedó incluido en tu paquete.`);
  }

  protected onTicketSearchInput(event: Event): void {
    const input = event.target as HTMLInputElement;
    const digits = input.value.replace(/\D/g, '');
    if (digits !== input.value) {
      input.value = digits;
      this.ticketSearchForm.controls.ticketNumber.setValue(digits);
    }
    this.clearTicketSearchResult();
  }

  protected clearTicketSearchResult(): void {
    this.ticketSearchMessage.set('');
    this.ticketSearchResult.set('');
    this.ticketSearchMatch.set(null);
  }

  protected clearSelectedTickets(): void {
    this.selectedNumbers.set([]);
    this.favoriteNumber.set(null);
    this.reservationError.set('');
  }

  protected continueToBuyerDetails(): void {
    const form = this.buyerFormHost?.nativeElement;
    if (!form || !this.selectedNumbers().length) return;
    form.scrollIntoView({ behavior: 'smooth', block: 'center' });
    const firstInvalid = form.querySelector<HTMLInputElement>('input:invalid');
    window.setTimeout(() => firstInvalid?.focus(), 250);
  }

  protected minimumTicketsSatisfied(): boolean {
    const raffle = this.activeRaffle();
    return !!raffle && this.selectedNumbers().length >= (raffle.minimumTicketsPerOrder ?? 1);
  }

  protected packageAvailable(size: number): boolean {
    const raffle = this.activeRaffle();
    return !!raffle &&
      size >= (raffle.minimumTicketsPerOrder ?? 1) &&
      size <= this.totalAvailable();
  }

  protected async selectRandomPackage(size: number): Promise<void> {
    const raffle = this.activeRaffle();
    if (!raffle || this.selectingPackage() || !this.packageAvailable(size)) return;

    this.selectingPackage.set(true);
    this.reservationError.set('');
    try {
      const ticketNumbers = await this.api.getRandomAvailableTickets(raffle.id, size);
      const favorite = this.favoriteNumber();
      this.selectedNumbers.set(favorite === null || ticketNumbers.includes(favorite)
        ? ticketNumbers
        : [...ticketNumbers.slice(0, -1), favorite]);
    } catch (error) {
      this.reservationError.set(this.api.errorMessage(error));
    } finally {
      this.selectingPackage.set(false);
    }
  }

  protected toggleTicket(number: number): void {
    const selected = this.selectedNumbers();
    if (selected.includes(number)) {
      this.selectedNumbers.set(selected.filter((ticket) => ticket !== number));
      return;
    }
    const limit = this.activeRaffle()?.maxTicketsPerOrder ?? 0;
    if (selected.length >= limit) {
      this.reservationError.set(`Puedes elegir hasta ${limit} números por reserva.`);
      return;
    }
    this.reservationError.set('');
    this.selectedNumbers.set([...selected, number]);
  }

  protected async submitReservation(): Promise<void> {
    const raffle = this.activeRaffle();
    if (!raffle || this.reserving()) return;

    this.buyerForm.markAllAsTouched();
    this.reservationError.set('');
    if (this.buyerForm.invalid) return;
    if (!this.selectedNumbers().length) {
      this.reservationError.set('Elige al menos un número para continuar.');
      return;
    }
    if (!this.minimumTicketsSatisfied()) {
      this.reservationError.set(
        `Debes reservar al menos ${raffle.minimumTicketsPerOrder ?? 1} boletas por compra.`,
      );
      return;
    }

    const buyer = this.buyerForm.getRawValue();
    this.reserving.set(true);
    try {
      const result = await this.api.reserveTickets(raffle.id, {
        buyer: {
          fullName: buyer.fullName.trim(),
          phone: buyer.phone.trim(),
          email: buyer.email.trim() || null,
          documentType: null,
          documentNumber: null,
        },
        ticketNumbers: this.selectedNumbers(),
      });
      this.reservation.set(result);
      this.persistConfirmedReservation(raffle, result);
      this.paymentStatus.set(null);
      this.checkoutError.set('');
      this.buyerForm.reset();
      await this.loadRaffles();
      afterNextRender(
        () => void this.loadCheckout(result.orderCode),
        { injector: this.injector },
      );
    } catch (error) {
      this.reservationError.set(this.api.errorMessage(error));
    } finally {
      this.reserving.set(false);
    }
  }

  protected backToRaffles(): void {
    this.closeRaffle();
    document.querySelector('#sorteos')?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  protected closeRaffle(): void {
    this.activeRaffle.set(null);
    this.reservation.set(null);
    this.paymentStatus.set(null);
    this.clearConfirmedReservation();
  }

  protected async refreshPaymentStatus(): Promise<void> {
    const orderCode = this.reservation()?.orderCode;
    if (!orderCode || this.checkingPayment()) return;

    this.checkingPayment.set(true);
    try {
      this.paymentStatus.set(await this.api.getPaymentStatus(orderCode));
    } catch (error) {
      this.checkoutError.set(this.api.errorMessage(error));
    } finally {
      this.checkingPayment.set(false);
    }
  }

  private async loadCheckout(orderCode: string): Promise<void> {
    try {
      const checkout = await this.api.prepareCheckout(orderCode);
      const host = this.checkoutHost?.nativeElement;
      if (!host) {
        throw new Error('No pudimos mostrar el formulario de pago.');
      }

      host.replaceChildren();
      const form = this.renderer.createElement('form') as HTMLFormElement;
      form.addEventListener('submit', event => event.preventDefault());
      const script = this.renderer.createElement('script') as HTMLScriptElement;
      this.renderer.setAttribute(script, 'src', 'https://checkout.wompi.co/widget.js');
      this.renderer.setAttribute(script, 'data-render', 'button');
      this.renderer.setAttribute(script, 'data-public-key', checkout.publicKey);
      this.renderer.setAttribute(script, 'data-currency', checkout.currency);
      this.renderer.setAttribute(script, 'data-amount-in-cents', String(checkout.amountInCents));
      this.renderer.setAttribute(script, 'data-reference', checkout.reference);
      this.renderer.setAttribute(script, 'data-signature:integrity', checkout.integritySignature);
      this.renderer.setAttribute(script, 'data-expiration-time', checkout.expirationTime);
      if (checkout.redirectUrl) {
        this.renderer.setAttribute(script, 'data-redirect-url', checkout.redirectUrl);
      }
      if (checkout.customerEmail) {
        this.renderer.setAttribute(script, 'data-customer-data:email', checkout.customerEmail);
      }
      if (checkout.customerFullName) {
        this.renderer.setAttribute(script, 'data-customer-data:full-name', checkout.customerFullName);
      }
      // Wompi draws its button when the script loads; bring it into view then.
      script.addEventListener('load', () => host.scrollIntoView({ behavior: 'smooth', block: 'center' }));
      this.renderer.appendChild(form, script);
      this.renderer.appendChild(host, form);
    } catch (error) {
      this.checkoutError.set(this.api.errorMessage(error));
    }
  }

  protected formatMoney(amount: number, currency: string): string {
    return new Intl.NumberFormat('es-CO', {
      style: 'currency',
      currency: currency || 'COP',
      maximumFractionDigits: 0,
    }).format(amount);
  }

  protected formatDate(value: string | null): string {
    if (!value) return 'Sin fecha límite';
    return new Intl.DateTimeFormat('es-CO', {
      dateStyle: 'medium',
      timeStyle: 'short',
    }).format(new Date(value));
  }

  protected formatTicketNumber(number: number): string {
    const end = this.activeRaffle()?.ticketEndNumber ?? number;
    return String(number).padStart(Math.max(2, String(Math.abs(end)).length), '0');
  }

  protected formatTicketList(numbers: number[]): string {
    return numbers.map((number) => this.formatTicketNumber(number)).join(', ');
  }

  protected formatOrderTicketList(order: ClientOrder): string {
    const width = Math.max(2, String(Math.abs(order.ticketEndNumber)).length);
    return order.ticketNumbers.map((number) => String(number).padStart(width, '0')).join(', ');
  }

  protected orderStatusLabel(status: string): string {
    const labels: Record<string, string> = {
      PENDING: 'Pendiente',
      RESERVED: 'Reservada',
      PAID: 'Pagada',
      EXPIRED: 'Vencida',
      CANCELLED: 'Cancelada',
      REFUNDED: 'Reembolsada',
    };
    return labels[status] ?? status;
  }
}
