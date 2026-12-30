const raffleGrid = document.querySelector('#raffle-grid');
const detailSection = document.querySelector('#raffle-detail');
const detailContent = document.querySelector('#raffle-detail-content');
const loginPanel = document.querySelector('#login-panel');
const adminPanel = document.querySelector('#admin-panel');
const raffleFormCard = document.querySelector('#raffle-form-card');
const raffleSellerFilter = document.querySelector('#raffle-seller-filter');
const raffleSellerFilterContainer = document.querySelector('#raffle-seller-filter-container');
const toast = document.querySelector('#toast');

let currentUser = null;
let accountFormRole = 'CLIENT';
let activeRaffle = null;
let ticketPage = 0;
let ticketTotalPages = 0;
let ordersPage = 0;
let returnToRaffleForm = false;
let returnToClientForm = false;
let selectedTickets = new Set();
let favoriteTicket = null;
let toastTimer;
let passwordResetToken = null;

const statusNames = {
	DRAFT: 'Borrador',
	ACTIVE: 'Activo',
	PAUSED: 'Pausado',
	COMPLETED: 'Completado',
	CANCELLED: 'Cancelado'
};

const paymentStatusNames = {
	PENDING: 'Pendiente',
	APPROVED: 'Aprobado',
	REJECTED: 'Rechazado',
	CANCELLED: 'Cancelado'
};

const orderStatusNames = {
	PENDING: 'Pendiente',
	RESERVED: 'Reservada',
	PAID: 'Pagada',
	EXPIRED: 'Vencida',
	CANCELLED: 'Cancelada',
	REFUNDED: 'Reembolsada'
};

function paymentStatusLabel(status) {
	return paymentStatusNames[status] || status || 'Sin pago registrado';
}

function escapeHtml(value) {
	return String(value ?? '').replace(/[&<>"']/g, character => ({
		'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
	})[character]);
}

function showToast(message, isError = false) {
	toast.textContent = message;
	toast.classList.toggle('error', isError);
	toast.classList.add('visible');
	window.clearTimeout(toastTimer);
	toastTimer = window.setTimeout(() => toast.classList.remove('visible'), 4200);
}

async function api(path, options = {}) {
	const response = await fetch(path, {
		credentials: 'same-origin',
		...options,
		headers: {
			...(options.body && !(options.body instanceof FormData)
				? { 'Content-Type': 'application/json' }
				: {}),
			...(options.headers || {})
		}
	});
	if (response.status === 204) return null;
	const contentType = response.headers.get('content-type') || '';
	const body = contentType.includes('json') ? await response.json() : await response.text();
	if (!response.ok) {
		const detail = typeof body === 'object' ? body.detail || body.message : body;
		throw new Error(detail || `La solicitud falló (${response.status}).`);
	}
	return body;
}

async function csrfHeaders() {
	const token = await api('/api/csrf');
	return { [token.headerName]: token.token };
}

function formatMoney(amount, currency) {
	return new Intl.NumberFormat('es-CO', {
		style: 'currency',
		currency: currency || 'COP',
		maximumFractionDigits: 0
	}).format(Number(amount));
}

function formatCommissionMoney(amount, currency) {
	return new Intl.NumberFormat('es-CO', {
		style: 'currency',
		currency: currency || 'COP',
		maximumFractionDigits: 2
	}).format(Number(amount));
}

function formatTicketNumber(number, raffle = activeRaffle) {
	const rangeEnd = Number(raffle?.ticketEndNumber ?? number);
	const width = Math.max(2, String(Math.abs(rangeEnd)).length);
	return String(number).padStart(width, '0');
}

function formatDate(value) {
	if (!value) return 'Sin fecha límite';
	return new Intl.DateTimeFormat('es-CO', {
		dateStyle: 'medium', timeStyle: 'short'
	}).format(new Date(value));
}

function renderSalesProgress(raffle) {
	const total = raffle.ticketEndNumber - raffle.ticketStartNumber + 1;
	const sold = raffle.soldTickets;
	if (!Number.isSafeInteger(total) || total <= 0 ||
			!Number.isSafeInteger(sold) || sold < 0 || sold > total) {
		return '<p class="sales-progress-unavailable">Progreso de ventas no disponible.</p>';
	}
	const percentage = Math.round((sold / total) * 1000000) / 10000;
	return `<div class="sales-progress">
		<div class="sales-progress-label"><span>Boletos vendidos</span><strong>${percentage.toLocaleString('es-CO', { maximumFractionDigits: 4 })}%</strong></div>
		<progress value="${percentage}" max="100" aria-label="Porcentaje de boletos vendidos en ${escapeHtml(raffle.name)}"></progress>
	</div>`;
}

async function loadRaffles() {
	try {
		const raffles = await api('/api/raffles');
		if (!raffles.length) {
			raffleGrid.innerHTML = '<div class="empty-state">Todavía no hay sorteos disponibles. Vuelve pronto para encontrar tu próxima oportunidad.</div>';
			return;
		}
		raffleGrid.innerHTML = raffles.map((raffle, index) => `
			<article class="raffle-card">
				<div class="raffle-card-art${raffle.prizeImageUrl ? ' raffle-card-art-with-image' : ''}">
					${raffle.prizeImageUrl
						? `<img class="raffle-prize-image" src="${escapeHtml(raffle.prizeImageUrl)}" alt="Premio de ${escapeHtml(raffle.name)}" loading="lazy">`
						: `<span class="card-ticket">${String(index + 1).padStart(2, '0')}</span>`}
				</div>
				<div class="raffle-card-content">
					<span class="raffle-status">Ventas activas</span>
					<h3>${escapeHtml(raffle.name)}</h3>
					<p class="raffle-card-description">${escapeHtml(raffle.description || 'Elige tus números y participa en este sorteo.')}</p>
					<p class="raffle-card-description">Organizado por: ${escapeHtml(raffle.ownerFullName || 'Propietario no disponible')}</p>
					<div class="raffle-card-meta">
						<div><small>Desde</small><strong>${formatMoney(raffle.ticketPrice, raffle.currency)}</strong></div>
						<div class="ticket-left"><small>Disponibles</small><strong>${Number(raffle.availableTickets).toLocaleString('es-CO')}</strong></div>
					</div>
					${renderSalesProgress(raffle)}
					<button class="button button-dark" type="button" data-raffle-id="${Number(raffle.id)}">Elegir números <span aria-hidden="true">→</span></button>
				</div>
			</article>`).join('');
		raffleGrid.querySelectorAll('[data-raffle-id]').forEach(button => {
			button.addEventListener('click', () => openRaffle(Number(button.dataset.raffleId)));
		});
	} catch (error) {
		raffleGrid.innerHTML = `<div class="empty-state">No pudimos cargar los sorteos. ${escapeHtml(error.message)}</div>`;
	}
}

async function openRaffle(raffleId) {
	try {
		activeRaffle = await api(`/api/raffles/${raffleId}`);
		ticketPage = 0;
		selectedTickets = new Set();
		favoriteTicket = null;
		renderRaffleDetail();
		detailSection.hidden = false;
		detailSection.scrollIntoView({ behavior: 'smooth', block: 'start' });
		await loadTicketPage();
	} catch (error) {
		showToast(error.message, true);
	}
}

function renderRaffleDetail() {
	detailContent.innerHTML = `
		<div class="detail-heading">
			<div><p class="eyebrow eyebrow-dark">${isSellerUser() ? 'REGISTRA UNA VENTA' : 'PARTICIPA EN EL SORTEO'}</p><h2>${escapeHtml(activeRaffle.name)}</h2>
			<p>${escapeHtml(activeRaffle.description || 'Selecciona los números que quieras reservar. Los números se confirman al completar tu reserva.')}</p>
			<p>Organizado por: <strong>${escapeHtml(activeRaffle.ownerFullName || 'Propietario no disponible')}</strong></p>
			<p class="selection-summary">Rango de números: <strong>${formatTicketNumber(activeRaffle.ticketStartNumber)} – ${formatTicketNumber(activeRaffle.ticketEndNumber)}</strong> · Cierra: <strong>${escapeHtml(formatDate(activeRaffle.salesEndAt))}</strong></p></div>
			<div class="price-pill">${formatMoney(activeRaffle.ticketPrice, activeRaffle.currency)} <span style="font-size:10px;font-weight:500">/ boleto</span></div>
		</div>
		${activeRaffle.prizeImageUrl
			? `<img class="detail-prize-image" src="${escapeHtml(activeRaffle.prizeImageUrl)}" alt="Premio de ${escapeHtml(activeRaffle.name)}">`
			: ''}
		<div class="ticket-area">
			<div class="ticket-toolbar"><h3>${activeRaffle.ticketSalesMode === 'PACKAGES' ? 'Escoge tu paquete' : 'Escoge tus números'}</h3><span id="available-count"></span></div>
			<p class="terms-note">Compra mínima: ${Number(activeRaffle.minimumTicketsPerOrder || 1)} boletas.</p>
			<div class="ticket-packages"${activeRaffle.ticketSalesMode === 'INDIVIDUAL' ? ' hidden style="display:none"' : ''}>
				<div><strong>Elige tu jugada</strong><span>Seleccionamos números disponibles al azar. Tú confirmas la reserva.</span></div>
				<div class="ticket-package-actions">
					${[
						{ size: 10, name: 'Inicial', message: 'Tu entrada al sorteo. Diez oportunidades para empezar a soñar.' },
						{ size: 20, name: 'Fuerte', message: 'Duplica las oportunidades del paquete inicial.', recommended: true },
						{ size: 50, name: 'VIP', message: 'La jugada con mayor número de oportunidades.' }
					].map(item => `
						<button class="ticket-package${item.recommended ? ' recommended' : ''}" type="button" data-ticket-package="${item.size}" disabled>
							${item.recommended ? '<span class="package-badge">MÁS ELEGIDO</span>' : ''}
							<span class="package-name">${item.name}</span>
							<strong>${item.size} boletas</strong>
							<span class="package-message">${item.message}</span>
							<b>${formatMoney(item.size * Number(activeRaffle.ticketPrice), activeRaffle.currency)}</b>
						</button>
					`).join('')}
				</div>
			</div>
			<form id="ticket-search-form" class="number-search">
				<label for="ticket-number-search">${activeRaffle.ticketSalesMode === 'PACKAGES' ? 'Busca un número para incluirlo en tu paquete' : '¿Buscas un número específico?'}</label>
				<div class="number-search-controls">
					<input id="ticket-number-search" name="ticketNumber" type="text" inputmode="numeric" required pattern="[0-9]*" autocomplete="off"
						maxlength="${formatTicketNumber(activeRaffle.ticketEndNumber).length}"
						placeholder="${'0'.repeat(formatTicketNumber(activeRaffle.ticketEndNumber).length)}"
						style="width: calc(${formatTicketNumber(activeRaffle.ticketEndNumber).length}ch + 48px)">
					<button class="button button-dark" type="submit">Buscar número</button>
				</div>
				<p id="ticket-search-message" class="terms-note" role="status"></p>
			</form>
			<div class="selected-ticket-panel selected-ticket-panel-top">
				<div class="selection-summary">
					<p><strong>Boletas seleccionadas:</strong> <span id="selection-count">0</span></p>
					<div class="selected-ticket-heading-actions">
						<button id="continue-ticket-selection" class="button button-dark" type="button" disabled>Continuar con la compra →</button>
						<button id="clear-ticket-selection" class="button button-outline" type="button" disabled>Limpiar selección</button>
					</div>
				</div>
				<div id="selected-ticket-chips" class="selected-ticket-chips"></div>
				<p id="minimum-warning" class="form-error" role="status"></p>
			</div>
			<div id="ticket-grid" class="ticket-grid"><div class="loading-card"><span class="spinner"></span> Consultando números…</div></div>
			<div id="ticket-pagination" class="ticket-pagination"></div>
		</div>
		<form id="buyer-form" class="buyer-form">
			<h3>${isSellerUser() ? 'Datos del comprador' : 'Tus datos para la reserva'}</h3>
			<label class="field">Nombre completo<input name="fullName" required maxlength="160" autocomplete="name" placeholder="Nombre y apellido"></label>
			<label class="field">Teléfono<input name="phone" type="tel" required maxlength="30" autocomplete="tel" placeholder="+57 300 000 0000"></label>
			<label class="field field-wide">Correo electrónico <span style="font-weight:400">(opcional)</span><input name="email" type="email" maxlength="254" autocomplete="email" placeholder="tu@correo.com"></label>
			<p class="terms-note field-wide"><a href="/terminos.html" target="_blank" rel="noopener noreferrer">Ver términos y condiciones</a>.</p>
			<p id="reservation-error" class="form-error field-wide" role="alert"></p>
			<button class="button button-dark field-wide" type="submit">${isSellerUser() ? 'Registrar venta y reservar' : 'Reservar mis números'} <span aria-hidden="true">→</span></button>
		</form>`;
	detailContent.querySelector('#ticket-search-form').addEventListener('submit', searchTicketNumber);
	detailContent.querySelector('#ticket-number-search').addEventListener('input', event => {
		event.target.value = event.target.value.replace(/\D/g, '');
	});
	detailContent.querySelector('#buyer-form').addEventListener('submit', submitReservation);
	detailContent.querySelector('#clear-ticket-selection').addEventListener('click', clearTicketSelection);
	detailContent.querySelector('#continue-ticket-selection').addEventListener('click', continueTicketSelection);
	detailContent.querySelectorAll('[data-ticket-package]').forEach(button => {
		button.addEventListener('click', () => selectRandomTicketPackage(Number(button.dataset.ticketPackage)));
	});
}

async function loadTicketPage() {
	const grid = detailContent.querySelector('#ticket-grid');
	grid.innerHTML = '<div class="loading-card"><span class="spinner"></span> Consultando números…</div>';
	try {
		const result = await api(`/api/raffles/${activeRaffle.id}/tickets?page=${ticketPage}&size=50`);
		const digits = Math.max(
			String(Math.abs(activeRaffle.ticketStartNumber)).length,
			String(Math.abs(activeRaffle.ticketEndNumber)).length
		);
		grid.className = `ticket-grid ${digits >= 6 ? 'ticket-grid-long' : digits >= 4 ? 'ticket-grid-medium' : 'ticket-grid-short'}`;
		ticketTotalPages = result.totalPages;
		detailContent.querySelector('#available-count').textContent =
			`${Number(result.totalElements).toLocaleString('es-CO')} números disponibles`;
		detailContent.querySelectorAll('[data-ticket-package]').forEach(button => {
			const size = Number(button.dataset.ticketPackage);
			button.disabled = size > Number(result.totalElements)
				|| size < Number(activeRaffle.minimumTicketsPerOrder || 1);
		});
		if (activeRaffle.ticketSalesMode === 'PACKAGES') {
			grid.innerHTML = '';
			grid.hidden = true;
			grid.style.display = 'none';
			updateSelectionCount();
			return;
		}
		const numbers = result.ticketNumbers;
		grid.innerHTML = numbers.length ? numbers.map(number => `
			<button class="ticket-option${selectedTickets.has(number) ? ' selected' : ''}" type="button"
				data-ticket="${number}"
				aria-pressed="${selectedTickets.has(number)}">${formatTicketNumber(number)}</button>`).join('') :
			'<div class="empty-state">No hay números disponibles en esta página.</div>';
		grid.querySelectorAll('[data-ticket]').forEach(button => {
			button.addEventListener('click', () => toggleTicket(Number(button.dataset.ticket)));
		});
		const pagination = detailContent.querySelector('#ticket-pagination');
		pagination.innerHTML = ticketTotalPages > 1 ? `
			<button type="button" data-page="previous" ${ticketPage === 0 ? 'disabled' : ''}>← Anterior</button>
			<span>Página ${ticketPage + 1} de ${ticketTotalPages}</span>
			<button type="button" data-page="next" ${ticketPage + 1 >= ticketTotalPages ? 'disabled' : ''}>Siguiente →</button>` : '';
		pagination.querySelector('[data-page="previous"]')?.addEventListener('click', () => changeTicketPage(-1));
		pagination.querySelector('[data-page="next"]')?.addEventListener('click', () => changeTicketPage(1));
		updateSelectionCount();
	} catch (error) {
		grid.innerHTML = `<div class="empty-state">No pudimos cargar los números: ${escapeHtml(error.message)}</div>`;
	}
}

async function selectRandomTicketPackage(size) {
	const error = detailContent.querySelector('#reservation-error');
	const buttons = detailContent.querySelectorAll('[data-ticket-package]');
	buttons.forEach(button => button.disabled = true);
	error.textContent = '';
	try {
		const numbers = await api(`/api/raffles/${activeRaffle.id}/tickets/random?count=${size}`);
		if (favoriteTicket !== null && !numbers.includes(favoriteTicket)) {
			numbers[numbers.length - 1] = favoriteTicket;
		}
		selectedTickets = new Set(numbers);
		detailContent.querySelectorAll('[data-ticket]').forEach(button => {
			const selected = selectedTickets.has(Number(button.dataset.ticket));
			button.classList.toggle('selected', selected);
			button.setAttribute('aria-pressed', String(selected));
		});
		updateSelectionCount();
		error.closest('.buyer-form').scrollIntoView({ behavior: 'smooth', block: 'nearest' });
	} catch (requestError) {
		error.textContent = requestError.message;
	} finally {
		const availableCount = Number(activeRaffle.availableTickets);
		buttons.forEach(button => {
			const packageSize = Number(button.dataset.ticketPackage);
			button.disabled = packageSize > availableCount
				|| packageSize < Number(activeRaffle.minimumTicketsPerOrder || 1);
		});
	}
}

function toggleTicket(number) {
	if (selectedTickets.has(number)) {
		selectedTickets.delete(number);
	} else if (selectedTickets.size >= activeRaffle.maxTicketsPerOrder) {
		showToast(`Puedes reservar máximo ${activeRaffle.maxTicketsPerOrder} números por orden.`, true);
		return;
	} else {
		selectedTickets.add(number);
	}
	const button = detailContent.querySelector(`[data-ticket="${number}"]`);
	button?.classList.toggle('selected', selectedTickets.has(number));
	button?.setAttribute('aria-pressed', String(selectedTickets.has(number)));
	updateSelectionCount();
}

function updateSelectionCount() {
	const count = detailContent.querySelector('#selection-count');
	if (count) count.textContent = String(selectedTickets.size);
	const clearButton = detailContent.querySelector('#clear-ticket-selection');
	if (clearButton) clearButton.disabled = selectedTickets.size === 0;
	const continueButton = detailContent.querySelector('#continue-ticket-selection');
	if (continueButton) continueButton.disabled = selectedTickets.size === 0;
	const reserveButton = detailContent.querySelector('#buyer-form button[type="submit"]');
	if (reserveButton) {
		reserveButton.disabled = selectedTickets.size < Number(activeRaffle.minimumTicketsPerOrder || 1);
	}
	const warning = detailContent.querySelector('#minimum-warning');
	if (warning) {
		const minimum = Number(activeRaffle.minimumTicketsPerOrder || 1);
		const missing = minimum - selectedTickets.size;
		warning.textContent = selectedTickets.size && missing > 0
			? `El mínimo de compra es de ${minimum} boletas. Te ${missing === 1 ? 'falta 1 boleta' : `faltan ${missing} boletas`}.`
			: '';
	}
	const chips = detailContent.querySelector('#selected-ticket-chips');
	if (chips) {
		chips.innerHTML = [...selectedTickets]
			.sort((left, right) => left - right)
			.map(number => activeRaffle.ticketSalesMode === 'PACKAGES'
				? `<span class="selected-ticket-chip">${escapeHtml(formatTicketNumber(number))}</span>`
				: `<button class="selected-ticket-chip" type="button" data-remove-ticket="${number}">
				${escapeHtml(formatTicketNumber(number))} <span aria-hidden="true">×</span>
			</button>`).join('');
		chips.querySelectorAll('[data-remove-ticket]').forEach(button => {
			button.addEventListener('click', () => toggleTicket(Number(button.dataset.removeTicket)));
		});
	}
}

function clearTicketSelection() {
	selectedTickets.clear();
	favoriteTicket = null;
	detailContent.querySelectorAll('[data-ticket]').forEach(button => {
		button.classList.remove('selected');
		button.setAttribute('aria-pressed', 'false');
	});
	updateSelectionCount();
}

function continueTicketSelection() {
	if (!selectedTickets.size) return;
	const form = detailContent.querySelector('#buyer-form');
	form.scrollIntoView({ behavior: 'smooth', block: 'center' });
	window.setTimeout(() => form.querySelector('input:invalid')?.focus(), 250);
}

async function searchTicketNumber(event) {
	event.preventDefault();
	const form = event.currentTarget;
	const message = form.querySelector('#ticket-search-message');
	const ticketNumber = Number(new FormData(form).get('ticketNumber'));
	message.textContent = '';
	try {
		const page = await api(`/api/raffles/${activeRaffle.id}/tickets?ticketNumber=${ticketNumber}&size=50`);
		const formatted = formatTicketNumber(ticketNumber);
		if (!selectedTickets.has(ticketNumber) && !page.ticketNumbers.includes(ticketNumber)) {
			message.textContent = `El número ${formatted} no está disponible.`;
			return;
		}
		if (activeRaffle.ticketSalesMode !== 'PACKAGES') {
			ticketPage = page.page;
			await loadTicketPage();
			const button = detailContent.querySelector(`[data-ticket="${ticketNumber}"]`);
			button?.classList.add('search-match');
			button?.scrollIntoView({ behavior: 'smooth', block: 'center' });
			message.textContent = selectedTickets.has(ticketNumber)
				? `El número ${formatted} ya está seleccionado.`
				: `Encontramos el número ${formatted}. Está resaltado en la lista.`;
			return;
		}
		const numbers = [...selectedTickets];
		if (numbers.length && !selectedTickets.has(ticketNumber)) {
			const replaced = selectedTickets.has(favoriteTicket) ? numbers.indexOf(favoriteTicket) : numbers.length - 1;
			numbers[replaced] = ticketNumber;
			selectedTickets = new Set(numbers);
			updateSelectionCount();
		}
		favoriteTicket = ticketNumber;
		message.textContent = numbers.length
			? `El número ${formatted} quedó incluido en tu paquete.`
			: `El número ${formatted} está disponible. Elige un paquete para incluirlo.`;
	} catch (error) {
		message.textContent = error.message;
	}
}

async function changeTicketPage(direction) {
	ticketPage += direction;
	await loadTicketPage();
}

async function submitReservation(event) {
	event.preventDefault();
	const form = event.currentTarget;
	const error = form.querySelector('#reservation-error');
	error.textContent = '';
	if (!selectedTickets.size) {
		error.textContent = 'Selecciona al menos un número para continuar.';
		return;
	}
	const minimumTickets = Number(activeRaffle.minimumTicketsPerOrder || 1);
	if (selectedTickets.size < minimumTickets) {
		error.textContent = `Debes reservar al menos ${minimumTickets} boletas por compra.`;
		return;
	}
	const submitButton = form.querySelector('button[type="submit"]');
	submitButton.disabled = true;
	try {
		const values = new FormData(form);
		const reservation = await api(`/api/raffles/${activeRaffle.id}/reservations`, {
			method: 'POST',
			headers: await csrfHeaders(),
			body: JSON.stringify({
				buyer: {
					fullName: values.get('fullName'),
					phone: values.get('phone'),
					email: values.get('email') || null,
					documentType: null,
					documentNumber: null
				},
				ticketNumbers: [...selectedTickets]
			})
		});
		detailContent.innerHTML = `
			<div class="reservation-success">
				<p class="eyebrow eyebrow-dark">RESERVA CREADA</p>
				<h2>${isSellerUser() ? '¡Reserva para el comprador creada!' : '¡Tus números están apartados!'}</h2>
				<p>Guarda el código de la orden. La reserva vence el <strong>${escapeHtml(formatDate(reservation.expiresAt))}</strong>.</p>
				<div class="reservation-code"><span>CÓDIGO DE RESERVA</span><strong>${escapeHtml(reservation.orderCode)}</strong></div>
				<p>Números: <strong>${reservation.ticketNumbers.map(number => escapeHtml(formatTicketNumber(number))).join(', ')}</strong></p>
				<p>Total: <strong>${formatMoney(reservation.totalAmount, reservation.currency)}</strong></p>
				<p class="reservation-note">Paga ahora con Wompi. La reserva se confirmará cuando recibamos la notificación segura del pago.</p>
				<div id="wompi-checkout-area" class="field-wide">
					<div id="wompi-checkout" class="wompi-checkout"><span class="spinner"></span> Preparando pago seguro…</div>
					<p id="payment-result" class="payment-result" role="status" aria-live="polite"></p>
					<button id="check-payment-button" class="button button-outline" type="button">Ya pagué, consultar estado</button>
				</div>
				<button class="button button-dark" id="reservation-back" type="button">Volver a los sorteos</button>
			</div>`;
		detailContent.querySelector('#check-payment-button').addEventListener('click', () => {
			refreshPaymentStatus(reservation.orderCode);
		});
		await loadWompiCheckout(reservation);
		detailContent.querySelector('#reservation-back').addEventListener('click', () => {
			detailSection.hidden = true;
			document.querySelector('#raffles').scrollIntoView({ behavior: 'smooth', block: 'start' });
			loadRaffles();
		});
		await loadRaffles();
	} catch (requestError) {
		error.textContent = requestError.message;
		submitButton.disabled = false;
	}
}

async function loadWompiCheckout(reservation) {
	const checkoutArea = detailContent.querySelector('#wompi-checkout');
	try {
		const checkout = await api(
			`/api/payments/wompi/orders/${encodeURIComponent(reservation.orderCode)}/checkout`,
			{ method: 'POST', headers: await csrfHeaders() }
		);
		checkoutArea.replaceChildren();
		const form = document.createElement('form');
		form.addEventListener('submit', event => event.preventDefault());
		const script = document.createElement('script');
		script.src = 'https://checkout.wompi.co/widget.js';
		script.setAttribute('data-render', 'button');
		script.setAttribute('data-public-key', checkout.publicKey);
		script.setAttribute('data-currency', checkout.currency);
		script.setAttribute('data-amount-in-cents', String(checkout.amountInCents));
		script.setAttribute('data-reference', checkout.reference);
		script.setAttribute('data-signature:integrity', checkout.integritySignature);
		script.setAttribute('data-expiration-time', checkout.expirationTime);
		if (checkout.redirectUrl) script.setAttribute('data-redirect-url', checkout.redirectUrl);
		if (checkout.customerEmail) script.setAttribute('data-customer-data:email', checkout.customerEmail);
		if (checkout.customerFullName) script.setAttribute('data-customer-data:full-name', checkout.customerFullName);
		// Wompi draws its button when the script loads; bring it into view then.
		script.addEventListener('load', () => checkoutArea.scrollIntoView({ behavior: 'smooth', block: 'center' }));
		form.append(script);
		checkoutArea.append(form);
	} catch (error) {
		checkoutArea.textContent = `No pudimos preparar el pago: ${error.message}`;
		showToast(error.message, true);
	}
}

async function refreshPaymentStatus(orderCode) {
	const button = detailContent.querySelector('#check-payment-button');
	const result = detailContent.querySelector('#payment-result');
	if (!button || !result) return;
	button.disabled = true;
	result.textContent = 'Consultando el estado con Winticket…';
	try {
		const status = await api(
			`/api/payments/wompi/orders/${encodeURIComponent(orderCode)}/status`
		);
		if (status.orderStatus === 'PAID' && status.paymentStatus === 'APPROVED') {
			result.textContent = 'Pago confirmado. Tus números ya están confirmados.';
			button.hidden = true;
		} else if (status.orderStatus === 'EXPIRED' || status.orderStatus === 'CANCELLED') {
			result.textContent = 'La reserva venció o fue cancelada. Elige nuevamente tus números.';
			button.hidden = true;
		} else if (status.paymentStatus) {
			result.textContent = `Estado del pago: ${paymentStatusLabel(status.paymentStatus)}.`;
		} else {
			result.textContent = 'Aún no recibimos confirmación del pago. Si ya pagaste, espera un momento y vuelve a consultar.';
		}
	} catch (error) {
		result.textContent = `No se pudo consultar el pago: ${error.message}`;
	} finally {
		button.disabled = false;
	}
}

async function showAdminView() {
	loginPanel.hidden = false;
	adminPanel.hidden = true;
	const loginError = document.querySelector('#login-error');
	const googleLoginOptions = document.querySelector('#google-login-options');
	const googleLoginFailed = new URLSearchParams(window.location.search).get('google_login') === 'failed';
	loginError.textContent = googleLoginFailed
		? 'No se pudo iniciar sesión con Google. Verifica que sea una cuenta cliente activa y vuelve a intentarlo.'
		: '';
	try {
		const googleStatus = await api('/api/auth/google/enabled');
		googleLoginOptions.hidden = !googleStatus.enabled;
	} catch (error) {
		googleLoginOptions.hidden = true;
		loginError.textContent = `No se pudo verificar el acceso con Google: ${error.message}`;
	}
	try {
		const user = await api('/api/auth/me');
		if (!user.roles?.some(role => role === 'ADMIN' || role === 'CLIENT' || role === 'SELLER')) {
			currentUser = null;
			document.querySelector('#login-error').textContent = 'Esta cuenta no tiene acceso al panel de gestión.';
			return;
		}
		currentUser = user;
		document.querySelector('.admin-heading h1').textContent =
			isSellerUser() ? 'Registra tus ventas.' : 'Gestiona tus sorteos.';
		document.querySelector('.admin-heading > p:last-child').textContent =
			isSellerUser()
				? 'Elige un sorteo y reserva números para tus compradores.'
				: 'Inicia sesión para administrar tus sorteos y consultar sus ventas.';
		document.querySelector('#admin-name').textContent = user.fullName;
		document.querySelector('#admin-name').hidden = false;
		document.querySelector('#logout-button').hidden = false;
		document.querySelector('[data-nav="admin"]').textContent = isSellerUser() ? 'Mis ventas' : 'Panel de gestión';
		document.querySelector('.header-link').innerHTML = `${isSellerUser() ? 'Mis ventas' : 'Acceso'} <span aria-hidden="true">↗</span>`;
		document.querySelector('#new-client-button').hidden = !isAdminUser();
		document.querySelector('#new-seller-button').hidden = !isAdminUser();
		document.querySelector('#commissions-view-button').hidden = !isAdminUser();
		document.querySelector('#seller-panel').hidden = !isSellerUser();
		document.querySelector('#raffle-toolbar').hidden = isSellerUser();
		document.querySelector('#admin-raffle-list').hidden = isSellerUser();
		document.querySelector('#admin-orders-view').hidden = isSellerUser();
		document.querySelector('#admin-commissions-view').hidden = true;
		document.querySelector('#back-to-raffles-button').hidden = isSellerUser();
		document.querySelector('#orders-view-button').hidden = isSellerUser();
		document.querySelector('#orders-title').textContent = isSellerUser() ? 'Mis ventas' : 'Reservas y pagos';
		document.querySelector('#orders-description').textContent = isSellerUser()
			? 'Consulta las órdenes y los números que has reservado para tus compradores.'
			: 'Consulta los números, quién los reservó y el estado de cada pago.';
		document.querySelector('#managed-raffles-title').textContent =
			isAdminUser() ? 'Todos los sorteos' : 'Mis sorteos';
		raffleSellerFilterContainer.hidden = isSellerUser();
		loginPanel.hidden = true;
		adminPanel.hidden = false;
		if (isSellerUser()) {
			document.querySelector('#raffle-toolbar').hidden = true;
			document.querySelector('#admin-raffle-list').hidden = true;
			document.querySelector('#admin-orders-view').hidden = false;
			await loadAdminOrders(0);
			return;
		}
		document.querySelector('#raffle-toolbar').hidden = false;
		document.querySelector('#admin-raffle-list').hidden = false;
		document.querySelector('#admin-orders-view').hidden = true;
		try {
			await loadSellerOptions();
		} catch (error) {
			showToast(`No se pudieron cargar los vendedores: ${error.message}`, true);
		}
		await loadAdminRaffles();
	} catch {
		currentUser = null;
		document.querySelector('#admin-name').hidden = true;
		document.querySelector('#logout-button').hidden = true;
	}
}

function isAdminUser() {
	return currentUser?.roles?.includes('ADMIN') === true;
}

function isSellerUser() {
	return currentUser?.roles?.includes('SELLER') === true;
}

function raffleApiBase() {
	return isAdminUser() ? '/api/admin/raffles' : '/api/client/raffles';
}

function ordersApiPath(parameters) {
	const base = isSellerUser()
		? '/api/seller/orders'
		: isAdminUser() ? '/api/admin/orders' : '/api/client/orders';
	return `${base}?${parameters.toString()}`;
}

async function handleLogin(event) {
	event.preventDefault();
	const form = event.currentTarget;
	const error = document.querySelector('#login-error');
	const submitButton = form.querySelector('button[type="submit"]');
	error.textContent = '';
	submitButton.disabled = true;
	try {
		const values = new FormData(form);
		await api('/api/auth/login', {
			method: 'POST',
			headers: await csrfHeaders(),
			body: JSON.stringify({ email: values.get('email'), password: values.get('password') })
		});
		form.reset();
		await showAdminView();
		if (adminPanel.hidden && !error.textContent) error.textContent = 'No se pudo confirmar la sesión.';
	} catch (loginError) {
		error.textContent = loginError.message;
	} finally {
		submitButton.disabled = false;
	}
}

async function handlePasswordResetRequest() {
	const form = document.querySelector('#login-form');
	const email = form.elements.email;
	const status = document.querySelector('#password-reset-request-status');
	const button = document.querySelector('#password-reset-request-button');
	status.textContent = '';
	if (!email.value.trim() || !email.validity.valid) {
		email.reportValidity();
		return;
	}

	button.disabled = true;
	try {
		await api('/api/auth/password-reset/request', {
			method: 'POST',
			headers: await csrfHeaders(),
			body: JSON.stringify({ email: email.value.trim() })
		});
		status.textContent = 'Si existe una cuenta con ese correo, recibirás un enlace para recuperar tu contraseña.';
	} catch (error) {
		status.textContent = error.message;
	} finally {
		button.disabled = false;
	}
}

async function handlePasswordReset(event) {
	event.preventDefault();
	const form = event.currentTarget;
	const error = document.querySelector('#password-reset-error');
	const [password, confirmPassword] = [form.elements.password.value, form.elements['confirm-password'].value];
	error.textContent = '';
	if (password !== confirmPassword) {
		error.textContent = 'Las contraseñas no coinciden.';
		return;
	}
	if (new TextEncoder().encode(password).length > 72) {
		error.textContent = 'La contraseña excede el límite permitido.';
		return;
	}

	const button = form.querySelector('button[type="submit"]');
	button.disabled = true;
	try {
		await api('/api/auth/password-reset/confirm', {
			method: 'POST',
			headers: await csrfHeaders(),
			body: JSON.stringify({ token: passwordResetToken, password })
		});
		passwordResetToken = null;
		form.reset();
		form.hidden = true;
		document.querySelector('#login-form').hidden = false;
		document.querySelector('#password-reset-request-status').textContent =
			'Tu contraseña se actualizó. Ya puedes iniciar sesión.';
	} catch (resetError) {
		error.textContent = resetError.message;
	} finally {
		button.disabled = false;
	}
}

function requestPasswordResetFromLogin() {
	const email = document.querySelector('#login-form').elements.email;
	const status = document.querySelector('#password-reset-request-status');
	status.textContent = '';
	if (!email.value.trim() || !email.validity.valid) {
		email.reportValidity();
		return;
	}
	handlePasswordResetRequest();
}

function restorePasswordResetFromLink() {
	const url = new URL(window.location.href);
	passwordResetToken = url.searchParams.get('reset_token');
	if (!passwordResetToken) return;
	url.searchParams.delete('reset_token');
	url.hash = '#admin';
	window.history.replaceState({}, document.title, `${url.pathname}${url.search}${url.hash}`);
	showView();
	document.querySelector('#login-form').hidden = true;
	document.querySelector('#password-reset-form').hidden = false;
}

async function handleLogout() {
	try {
		await api('/api/auth/logout', { method: 'POST', headers: await csrfHeaders() });
		currentUser = null;
		document.querySelector('#admin-name').hidden = true;
		document.querySelector('#logout-button').hidden = true;
		document.querySelector('[data-nav="admin"]').textContent = 'Panel de gestión';
		document.querySelector('.header-link').innerHTML = 'Acceso <span aria-hidden="true">↗</span>';
		document.querySelector('#seller-panel').hidden = true;
		loginPanel.hidden = false;
		adminPanel.hidden = true;
		document.querySelector('#client-form-card').hidden = true;
		raffleFormCard.hidden = true;
		showToast('Sesión cerrada.');
	} catch (error) {
		showToast(error.message, true);
	}
}

async function loadAdminRaffles() {
	const list = document.querySelector('#admin-raffle-list');
	list.innerHTML = '<div class="loading-card"><span class="spinner"></span> Cargando sorteos…</div>';
	try {
		const sellerId = raffleSellerFilter.value;
		const path = sellerId
			? `${raffleApiBase()}?sellerId=${encodeURIComponent(sellerId)}`
			: raffleApiBase();
		const raffles = await api(path);
		list.innerHTML = raffles.length ? raffles.map(raffle => `
			<article class="admin-raffle-row">
				<div><h3>${escapeHtml(raffle.name)}</h3><small>Propietario: ${escapeHtml(raffle.ownerFullName || (raffle.createdBy ? `Usuario #${raffle.createdBy}` : 'Sin propietario'))}${raffle.ownerEmail ? ` · ${escapeHtml(raffle.ownerEmail)}` : ''}</small><br><small>${escapeHtml(raffle.currency)} ${escapeHtml(raffle.ticketPrice)} por número · ${Number(raffle.ticketStartNumber)}–${Number(raffle.ticketEndNumber)}</small></div>
				<div><span class="status-badge status-${escapeHtml(raffle.status)}">${escapeHtml(statusNames[raffle.status] || raffle.status)}</span></div>
				<div><small>${escapeHtml(raffle.salesEndAt ? `Cierra ${formatDate(raffle.salesEndAt)}` : 'Sin fecha de cierre')}</small></div>
				<div class="row-actions">${renderRaffleActions(raffle)}</div>
			</article>`).join('') : '<div class="empty-state">Aún no has creado sorteos. Crea el primero para publicarlo.</div>';
		list.querySelectorAll('[data-edit]').forEach(button => {
			button.addEventListener('click', () => editRaffle(Number(button.dataset.edit)));
		});
		list.querySelectorAll('[data-cancel]').forEach(button => {
			button.addEventListener('click', () => cancelRaffle(Number(button.dataset.cancel)));
		});
		list.querySelectorAll('[data-status]').forEach(button => {
			button.addEventListener('click', () => changeRaffleStatus(
				Number(button.dataset.status), button.dataset.nextStatus));
		});
	} catch (error) {
		list.innerHTML = `<div class="empty-state">No pudimos cargar tus sorteos: ${escapeHtml(error.message)}</div>`;
	}
}

async function loadSellerOptions() {
	const selectedSellerId = raffleSellerFilter.value;
	const sellersPath = isAdminUser() ? '/api/admin/sellers' : '/api/client/sellers';
	const sellers = await api(sellersPath);
	raffleSellerFilter.innerHTML = '<option value="">Todos los vendedores</option>' + sellers
		.map(seller => `<option value="${Number(seller.id)}">${escapeHtml(seller.fullName)}</option>`)
		.join('');
	if (sellers.some(seller => String(seller.id) === selectedSellerId)) {
		raffleSellerFilter.value = selectedSellerId;
	}
}

function renderRaffleActions(raffle) {
	const actions = [];
	if (isAdminUser() || raffle.status === 'DRAFT') {
		actions.push(`<button type="button" data-edit="${Number(raffle.id)}">Editar</button>`);
	}
	if (isAdminUser()) {
		if (raffle.status !== 'COMPLETED' && raffle.status !== 'CANCELLED') {
			actions.push(`<button class="danger" type="button" data-cancel="${Number(raffle.id)}">Cancelar</button>`);
		}
		return actions.join('');
	}

	const nextStatus = {
		DRAFT: ['ACTIVE', 'Activar'],
		ACTIVE: ['PAUSED', 'Pausar'],
		PAUSED: ['ACTIVE', 'Reanudar']
	}[raffle.status];
	if (nextStatus) {
		actions.push(`<button type="button" data-status="${Number(raffle.id)}" data-next-status="${nextStatus[0]}">${nextStatus[1]}</button>`);
		actions.push(`<button class="danger" type="button" data-cancel="${Number(raffle.id)}">Cancelar</button>`);
	}
	return actions.join('');
}

async function showAdminOrders() {
	const clientFormCard = document.querySelector('#client-form-card');
	if ((!raffleFormCard.hidden || !clientFormCard.hidden)
			&& !window.confirm('El formulario del sorteo está abierto. ¿Quieres continuar y ocultarlo?')) {
		return;
	}
	returnToRaffleForm = !raffleFormCard.hidden;
	returnToClientForm = !clientFormCard.hidden;
	raffleFormCard.hidden = true;
	clientFormCard.hidden = true;
	document.querySelector('#raffle-toolbar').hidden = true;
	document.querySelector('#admin-raffle-list').hidden = true;
	document.querySelector('#admin-orders-view').hidden = false;
	document.querySelector('#admin-commissions-view').hidden = true;
	ordersPage = 0;
	await loadAdminOrders();
}

async function showAdminCommissions() {
	const clientFormCard = document.querySelector('#client-form-card');
	if ((!raffleFormCard.hidden || !clientFormCard.hidden)
			&& !window.confirm('Hay un formulario abierto. ¿Quieres continuar y ocultarlo?')) {
		return;
	}
	returnToRaffleForm = !raffleFormCard.hidden;
	returnToClientForm = !clientFormCard.hidden;
	raffleFormCard.hidden = true;
	clientFormCard.hidden = true;
	document.querySelector('#raffle-toolbar').hidden = true;
	document.querySelector('#admin-raffle-list').hidden = true;
	document.querySelector('#admin-orders-view').hidden = true;
	document.querySelector('#admin-commissions-view').hidden = false;
	await loadAdminCommissions();
}

async function loadAdminCommissions() {
	const tableWrap = document.querySelector('#commissions-table-wrap');
	const summary = document.querySelector('#commissions-summary');
	tableWrap.innerHTML = '<div class="loading-card"><span class="spinner"></span> Calculando comisiones…</div>';
	summary.textContent = '';
	try {
		const commissions = await api('/api/admin/commissions');
		if (!commissions.length) {
			summary.textContent = 'No hay órdenes de vendedor pagadas para calcular comisiones.';
			tableWrap.innerHTML = '';
			return;
		}
		summary.textContent = `${commissions.length} resumen${commissions.length === 1 ? '' : 'es'} por vendedor y moneda`;
		tableWrap.innerHTML = `
			<table class="orders-table commission-table">
				<thead><tr><th>Vendedor</th><th>Órdenes pagadas</th><th>Ventas pagadas</th><th>Comisión calculada</th></tr></thead>
				<tbody>${commissions.map(item => `<tr>
					<td><strong>${escapeHtml(item.sellerName)}</strong></td>
					<td>${Number(item.paidOrders).toLocaleString('es-CO')}</td>
					<td><strong>${formatCommissionMoney(item.paidSales, item.currency)}</strong></td>
					<td><strong>${formatCommissionMoney(item.commissionAmount, item.currency)}</strong></td>
				</tr>`).join('')}</tbody>
			</table>`;
	} catch (error) {
		tableWrap.innerHTML = `<div class="empty-state">No se pudieron calcular las comisiones: ${escapeHtml(error.message)}</div>`;
		summary.textContent = '';
	}
}

async function loadAdminOrders(page = ordersPage) {
	ordersPage = page;
	const tableWrap = document.querySelector('#orders-table-wrap');
	const status = document.querySelector('#orders-status-filter').value;
	const parameters = new URLSearchParams({ page: String(ordersPage), size: '25' });
	if (status) parameters.set('status', status);
	tableWrap.innerHTML = '<div class="loading-card"><span class="spinner"></span> Cargando reservas…</div>';
	try {
		const result = await api(ordersApiPath(parameters));
		document.querySelector('#orders-summary').textContent =
			`${Number(result.totalElements).toLocaleString('es-CO')} órdenes encontradas`;
		if (!result.content.length) {
			tableWrap.innerHTML = '<div class="empty-state">No hay órdenes para este filtro todavía.</div>';
			document.querySelector('#orders-pagination').innerHTML = '';
			return;
		}
		tableWrap.innerHTML = `
			<table class="orders-table">
				<thead><tr><th>Comprador</th><th>Sorteo y boletos</th><th>Total</th><th>Estado de orden</th><th>Pago</th><th>Fecha</th></tr></thead>
				<tbody>${result.content.map(order => {
					const ticketWidth = Math.max(2, String(Math.abs(Number(order.ticketEndNumber))).length);
					const tickets = order.ticketNumbers.length
						? order.ticketNumbers.map(number => String(number).padStart(ticketWidth, '0')).join(', ')
						: 'Sin boletos vigentes';
					const paymentStatus = order.paymentStatus
						? paymentStatusNames[order.paymentStatus] || order.paymentStatus
						: 'Sin pago registrado';
					const dateDetail = order.status === 'PAID' && order.paidAt
						? `Pagó ${formatDate(order.paidAt)}`
						: order.status === 'RESERVED' && order.reservationExpiresAt
							? `Vence ${formatDate(order.reservationExpiresAt)}`
							: formatDate(order.createdAt);
					return `<tr>
						<td><strong>${escapeHtml(order.buyerFullName)}</strong><small>${escapeHtml(order.buyerPhone)}</small>${order.buyerEmail ? `<small>${escapeHtml(order.buyerEmail)}</small>` : ''}</td>
						<td><strong>${escapeHtml(order.raffleName)}</strong><small class="order-code">Orden ${escapeHtml(order.orderCode)}</small><span class="order-tickets">${escapeHtml(tickets)}</span></td>
						<td><strong>${formatMoney(order.totalAmount, order.currency)}</strong></td>
						<td><span class="status-badge status-${escapeHtml(order.status)}">${escapeHtml(orderStatusNames[order.status] || order.status)}</span></td>
						<td><span class="payment-status">${escapeHtml(paymentStatus)}</span>${order.paymentProvider ? `<small>${escapeHtml(order.paymentProvider)}</small>` : ''}</td>
						<td><small>${escapeHtml(dateDetail)}</small></td>
					</tr>`;
				}).join('')}</tbody>
			</table>`;
		const pagination = document.querySelector('#orders-pagination');
		pagination.innerHTML = result.totalPages > 1 ? `
			<button class="button button-outline" type="button" data-orders-page="previous" ${ordersPage === 0 ? 'disabled' : ''}>← Anterior</button>
			<span>Página ${ordersPage + 1} de ${result.totalPages}</span>
			<button class="button button-outline" type="button" data-orders-page="next" ${ordersPage + 1 >= result.totalPages ? 'disabled' : ''}>Siguiente →</button>` : '';
		pagination.querySelector('[data-orders-page="previous"]')?.addEventListener('click', () => loadAdminOrders(ordersPage - 1));
		pagination.querySelector('[data-orders-page="next"]')?.addEventListener('click', () => loadAdminOrders(ordersPage + 1));
	} catch (error) {
		tableWrap.innerHTML = `<div class="empty-state">No se pudieron cargar las reservas: ${escapeHtml(error.message)}</div>`;
		document.querySelector('#orders-summary').textContent = '';
		document.querySelector('#orders-pagination').innerHTML = '';
	}
}

function showAdminRaffles() {
	document.querySelector('#admin-orders-view').hidden = true;
	document.querySelector('#admin-commissions-view').hidden = true;
	document.querySelector('#raffle-toolbar').hidden = false;
	document.querySelector('#admin-raffle-list').hidden = false;
	if (returnToRaffleForm) raffleFormCard.hidden = false;
	if (returnToClientForm) document.querySelector('#client-form-card').hidden = false;
	returnToRaffleForm = false;
	returnToClientForm = false;
}

function toLocalDateTime(value) {
	if (!value) return '';
	const date = new Date(value);
	return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
}

function toOffsetDateTime(value) {
	return value ? new Date(value).toISOString() : null;
}

function showRaffleForm(raffle = null) {
	const form = document.querySelector('#raffle-form');
	document.querySelector('#client-form-card').hidden = true;
	form.reset();
	form.elements.id.value = raffle?.id || '';
	form.elements.name.value = raffle?.name || '';
	form.elements.description.value = raffle?.description || '';
	form.elements.ticketStartNumber.value = raffle?.ticketStartNumber ?? 0;
	form.elements.ticketEndNumber.value = raffle?.ticketEndNumber ?? 99;
	form.elements.ticketPrice.value = raffle?.ticketPrice ?? '';
	form.elements.currency.value = raffle?.currency || 'COP';
	form.elements.maxTicketsPerOrder.value = raffle?.maxTicketsPerOrder ?? 5;
	form.elements.minimumTicketsPerOrder.value = raffle?.minimumTicketsPerOrder ?? 1;
	form.elements.ticketSalesMode.value = raffle?.ticketSalesMode || 'BOTH';
	form.elements.reservationMinutes.value = raffle?.reservationMinutes ?? 15;
	form.elements.sellerCommissionPercent.value = raffle?.sellerCommissionPercent ?? 0;
	form.elements.prizeImageUrl.value = raffle?.prizeImageUrl || '';
	document.querySelector('#remove-raffle-image-actions').hidden = !raffle?.id || !raffle?.prizeImageUrl;
	form.elements.status.value = isAdminUser() ? (raffle?.status || 'DRAFT') : 'DRAFT';
	document.querySelector('#raffle-status-field').hidden = !isAdminUser();
	form.elements.salesStartAt.value = toLocalDateTime(raffle?.salesStartAt);
	form.elements.salesEndAt.value = toLocalDateTime(raffle?.salesEndAt);
	form.elements.drawAt.value = toLocalDateTime(raffle?.drawAt);
	document.querySelector('#raffle-form-title').textContent = raffle ? 'Editar sorteo' : 'Nuevo sorteo';
	document.querySelector('#raffle-form-error').textContent = '';
	raffleFormCard.hidden = false;
	raffleFormCard.scrollIntoView({ behavior: 'smooth', block: 'start' });
}

async function editRaffle(raffleId) {
	try {
		showRaffleForm(await api(`${raffleApiBase()}/${raffleId}`));
	} catch (error) {
		showToast(error.message, true);
	}
}

async function saveRaffle(event) {
	event.preventDefault();
	const form = event.currentTarget;
	const error = document.querySelector('#raffle-form-error');
	error.textContent = '';
	const values = new FormData(form);
	const raffleId = values.get('id');
	const payload = {
		name: values.get('name'),
		description: values.get('description') || null,
		ticketStartNumber: Number(values.get('ticketStartNumber')),
		ticketEndNumber: Number(values.get('ticketEndNumber')),
		ticketPrice: Number(values.get('ticketPrice')),
		maxTicketsPerOrder: Number(values.get('maxTicketsPerOrder')),
		minimumTicketsPerOrder: Number(values.get('minimumTicketsPerOrder')),
		ticketSalesMode: values.get('ticketSalesMode'),
		reservationMinutes: Number(values.get('reservationMinutes')),
		sellerCommissionPercent: Number(values.get('sellerCommissionPercent')),
		currency: String(values.get('currency')).toUpperCase(),
		salesStartAt: toOffsetDateTime(values.get('salesStartAt')),
		salesEndAt: toOffsetDateTime(values.get('salesEndAt')),
		drawAt: toOffsetDateTime(values.get('drawAt')),
		status: values.get('status'),
		prizeImageUrl: String(values.get('prizeImageUrl')).trim() || null
	};
	const submitButton = form.querySelector('button[type="submit"]');
	submitButton.disabled = true;
	try {
		const savedRaffle = await api(raffleId ? `${raffleApiBase()}/${raffleId}` : raffleApiBase(), {
			method: raffleId ? 'PUT' : 'POST',
			headers: await csrfHeaders(),
			body: JSON.stringify(payload)
		});
		form.elements.id.value = savedRaffle.id;
		const imageFile = values.get('prizeImageFile');
		if (imageFile instanceof File && imageFile.size > 0) {
			const imageForm = new FormData();
			imageForm.append('image', imageFile);
			await api(`${raffleApiBase()}/${savedRaffle.id}/image`, {
				method: 'POST',
				headers: await csrfHeaders(),
				body: imageForm
			});
		}
		raffleFormCard.hidden = true;
		await loadAdminRaffles();
		await loadRaffles();
		showToast(raffleId ? 'Sorteo actualizado.' : 'Sorteo creado.');
	} catch (requestError) {
		error.textContent = requestError.message;
	} finally {
		submitButton.disabled = false;
	}
}

async function cancelRaffle(raffleId) {
	if (!window.confirm('¿Quieres cancelar este sorteo? Dejará de mostrarse al público.')) return;
	try {
		if (isAdminUser()) {
			await api(`${raffleApiBase()}/${raffleId}`, { method: 'DELETE', headers: await csrfHeaders() });
		} else {
			await api(`${raffleApiBase()}/${raffleId}/status`, {
				method: 'PATCH',
				headers: await csrfHeaders(),
				body: JSON.stringify({ status: 'CANCELLED' })
			});
		}
		await loadAdminRaffles();
		await loadRaffles();
		showToast('Sorteo cancelado.');
	} catch (error) {
		showToast(error.message, true);
	}
}

async function removeRaffleImage() {
	const form = document.querySelector('#raffle-form');
	const raffleId = form.elements.id.value;
	if (!raffleId || !window.confirm('¿Quieres eliminar la imagen actual de este sorteo?')) return;
	const button = document.querySelector('#remove-raffle-image-button');
	const error = document.querySelector('#raffle-form-error');
	button.disabled = true;
	error.textContent = '';
	try {
		await api(`${raffleApiBase()}/${raffleId}/image`, {
			method: 'DELETE',
			headers: await csrfHeaders()
		});
		form.elements.prizeImageUrl.value = '';
		form.elements.prizeImageFile.value = '';
		document.querySelector('#remove-raffle-image-actions').hidden = true;
		await loadAdminRaffles();
		await loadRaffles();
		showToast('Imagen eliminada.');
	} catch (requestError) {
		error.textContent = requestError.message;
	} finally {
		button.disabled = false;
	}
}

async function changeRaffleStatus(raffleId, status) {
	const label = status === 'ACTIVE' ? 'activar' : 'pausar';
	if (!window.confirm(`¿Quieres ${label} este sorteo?`)) return;
	try {
		await api(`${raffleApiBase()}/${raffleId}/status`, {
			method: 'PATCH',
			headers: await csrfHeaders(),
			body: JSON.stringify({ status })
		});
		await loadAdminRaffles();
		await loadRaffles();
		showToast(status === 'ACTIVE' ? 'Sorteo activado.' : 'Sorteo pausado.');
	} catch (error) {
		showToast(error.message, true);
	}
}

function showClientForm() {
	showAccountForm('CLIENT');
}

function showSellerForm() {
	showAccountForm('SELLER');
}

function showAccountForm(role) {
	accountFormRole = role;
	const form = document.querySelector('#client-form');
	form.reset();
	document.querySelector('#client-form-error').textContent = '';
	const isClient = role === 'CLIENT';
	document.querySelector('#account-form-eyebrow').textContent =
		isClient ? 'ACCESO A WINTICKET' : 'EQUIPO DE VENTAS';
	document.querySelector('#account-form-title').textContent =
		isClient ? 'Crear cuenta cliente' : 'Crear cuenta vendedor';
	form.querySelector('input[name="password"] + small').textContent =
		`Usa entre 12 y 72 caracteres. Compártela con el ${isClient ? 'cliente' : 'vendedor'} por un canal seguro.`;
	document.querySelector('#client-form-card').hidden = false;
	raffleFormCard.hidden = true;
	document.querySelector('#client-form-card').scrollIntoView({ behavior: 'smooth', block: 'start' });
}

async function createAccount(event) {
	event.preventDefault();
	const form = event.currentTarget;
	const error = document.querySelector('#client-form-error');
	error.textContent = '';
	const submitButton = form.querySelector('button[type="submit"]');
	submitButton.disabled = true;
	const isClient = accountFormRole === 'CLIENT';
	try {
		const values = new FormData(form);
		const created = await api(isClient ? '/api/admin/clients' : '/api/admin/sellers', {
			method: 'POST',
			headers: await csrfHeaders(),
			body: JSON.stringify({
				fullName: values.get('fullName'),
				email: values.get('email'),
				phone: values.get('phone') || null,
				password: values.get('password')
			})
		});
		form.reset();
		document.querySelector('#client-form-card').hidden = true;
		if (!isClient) {
			const option = document.createElement('option');
			option.value = String(created.id);
			option.textContent = created.fullName;
			raffleSellerFilter.add(option);
		}
		showToast(`Cuenta ${isClient ? 'cliente' : 'vendedor'} creada. Comparte las credenciales por un canal seguro.`);
	} catch (requestError) {
		error.textContent = requestError.message;
	} finally {
		submitButton.disabled = false;
	}
}

function showView() {
	const isAdmin = window.location.hash === '#admin';
	document.querySelector('#home-view').hidden = isAdmin;
	document.querySelector('#admin-view').hidden = !isAdmin;
	document.querySelectorAll('[data-nav]').forEach(link => {
		link.classList.toggle('active', link.dataset.nav === (isAdmin ? 'admin' : 'home'));
	});
	if (!isAdmin && !currentUser) {
		document.querySelector('[data-nav="admin"]').textContent = 'Panel de gestión';
		document.querySelector('.header-link').innerHTML = 'Acceso <span aria-hidden="true">↗</span>';
	}
	if (isAdmin) showAdminView();
}

document.querySelector('#login-form').addEventListener('submit', handleLogin);
document.querySelector('#password-reset-request-button').addEventListener('click', requestPasswordResetFromLogin);
document.querySelector('#password-reset-form').addEventListener('submit', handlePasswordReset);
document.querySelector('#password-reset-back-button').addEventListener('click', () => {
	passwordResetToken = null;
	document.querySelector('#password-reset-form').reset();
	document.querySelector('#password-reset-form').hidden = true;
	document.querySelector('#login-form').hidden = false;
});
document.querySelector('#logout-button').addEventListener('click', handleLogout);
document.querySelector('#raffle-form').addEventListener('submit', saveRaffle);
document.querySelector('#remove-raffle-image-button').addEventListener('click', removeRaffleImage);
document.querySelector('#orders-view-button').addEventListener('click', showAdminOrders);
document.querySelector('#commissions-view-button').addEventListener('click', showAdminCommissions);
document.querySelector('#commissions-refresh-button').addEventListener('click', loadAdminCommissions);
document.querySelector('#back-from-commissions-button').addEventListener('click', showAdminRaffles);
document.querySelector('#orders-status-filter').addEventListener('change', () => loadAdminOrders(0));
raffleSellerFilter.addEventListener('change', () => loadAdminRaffles());
document.querySelector('#orders-refresh-button').addEventListener('click', () => loadAdminOrders());
document.querySelector('#back-to-raffles-button').addEventListener('click', showAdminRaffles);
document.querySelector('#new-raffle-button').addEventListener('click', () => showRaffleForm());
document.querySelector('#new-client-button').addEventListener('click', showClientForm);
document.querySelector('#new-seller-button').addEventListener('click', showSellerForm);
document.querySelector('#client-form').addEventListener('submit', createAccount);
document.querySelector('#discard-client-button').addEventListener('click', () => {
	document.querySelector('#client-form-card').hidden = true;
});
document.querySelector('#cancel-client-button').addEventListener('click', () => {
	document.querySelector('#client-form-card').hidden = true;
});
document.querySelector('#discard-raffle-button').addEventListener('click', () => { raffleFormCard.hidden = true; });
document.querySelector('#cancel-edit-button').addEventListener('click', () => { raffleFormCard.hidden = true; });
document.querySelector('#back-to-raffles').addEventListener('click', () => {
	detailSection.hidden = true;
	document.querySelector('#raffles').scrollIntoView({ behavior: 'smooth', block: 'start' });
});
window.addEventListener('hashchange', showView);

loadRaffles();
showView();
restorePasswordResetFromLink();
