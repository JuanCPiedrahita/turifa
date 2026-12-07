const raffleGrid = document.querySelector('#raffle-grid');
const detailSection = document.querySelector('#raffle-detail');
const detailContent = document.querySelector('#raffle-detail-content');
const loginPanel = document.querySelector('#login-panel');
const adminPanel = document.querySelector('#admin-panel');
const raffleFormCard = document.querySelector('#raffle-form-card');
const toast = document.querySelector('#toast');

let activeRaffle = null;
let ticketPage = 0;
let ticketTotalPages = 0;
let ordersPage = 0;
let returnToRaffleForm = false;
let selectedTickets = new Set();
let toastTimer;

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
			...(options.body ? { 'Content-Type': 'application/json' } : {}),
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

async function loadRaffles() {
	try {
		const raffles = await api('/api/raffles');
		if (!raffles.length) {
			raffleGrid.innerHTML = '<div class="empty-state">Todavía no hay sorteos disponibles. Vuelve pronto para encontrar tu próxima oportunidad.</div>';
			return;
		}
		raffleGrid.innerHTML = raffles.map((raffle, index) => `
			<article class="raffle-card">
				<div class="raffle-card-art"><span class="card-ticket">${String(index + 1).padStart(2, '0')}</span></div>
				<div class="raffle-card-content">
					<span class="raffle-status">Ventas activas</span>
					<h3>${escapeHtml(raffle.name)}</h3>
					<p class="raffle-card-description">${escapeHtml(raffle.description || 'Elige tus números y participa en este sorteo.')}</p>
					<div class="raffle-card-meta">
						<div><small>Desde</small><strong>${formatMoney(raffle.ticketPrice, raffle.currency)}</strong></div>
						<div class="ticket-left"><small>Disponibles</small><strong>${Number(raffle.availableTickets).toLocaleString('es-CO')}</strong></div>
					</div>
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
			<div><p class="eyebrow eyebrow-dark">PARTICIPA EN EL SORTEO</p><h2>${escapeHtml(activeRaffle.name)}</h2>
			<p>${escapeHtml(activeRaffle.description || 'Selecciona los números que quieras reservar. Los números se confirman al completar tu reserva.')}</p>
			<p class="selection-summary">Rango de números: <strong>${formatTicketNumber(activeRaffle.ticketStartNumber)} – ${formatTicketNumber(activeRaffle.ticketEndNumber)}</strong> · Cierra: <strong>${escapeHtml(formatDate(activeRaffle.salesEndAt))}</strong></p></div>
			<div class="price-pill">${formatMoney(activeRaffle.ticketPrice, activeRaffle.currency)} <span style="font-size:10px;font-weight:500">/ boleto</span></div>
		</div>
		<div class="ticket-area">
			<div class="ticket-toolbar"><h3>Escoge tus números</h3><span id="available-count"></span></div>
			<div id="ticket-grid" class="ticket-grid"><div class="loading-card"><span class="spinner"></span> Consultando números…</div></div>
			<div id="ticket-pagination" class="ticket-pagination"></div>
			<p class="selection-summary">Seleccionados: <strong id="selection-count">0</strong> de ${Number(activeRaffle.maxTicketsPerOrder)}</p>
		</div>
		<form id="buyer-form" class="buyer-form">
			<h3>Tus datos para la reserva</h3>
			<label class="field">Nombre completo<input name="fullName" required maxlength="160" autocomplete="name" placeholder="Nombre y apellido"></label>
			<label class="field">Teléfono<input name="phone" type="tel" required maxlength="30" autocomplete="tel" placeholder="+57 300 000 0000"></label>
			<label class="field field-wide">Correo electrónico <span style="font-weight:400">(opcional)</span><input name="email" type="email" maxlength="254" autocomplete="email" placeholder="tu@correo.com"></label>
			<p id="reservation-error" class="form-error field-wide" role="alert"></p>
			<button class="button button-dark field-wide" type="submit">Reservar mis números <span aria-hidden="true">→</span></button>
		</form>`;
	detailContent.querySelector('#buyer-form').addEventListener('submit', submitReservation);
}

async function loadTicketPage() {
	const grid = detailContent.querySelector('#ticket-grid');
	grid.innerHTML = '<div class="loading-card"><span class="spinner"></span> Consultando números…</div>';
	try {
		const result = await api(`/api/raffles/${activeRaffle.id}/tickets?page=${ticketPage}&size=50`);
		ticketTotalPages = result.totalPages;
		detailContent.querySelector('#available-count').textContent =
			`${Number(result.totalElements).toLocaleString('es-CO')} números disponibles`;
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
				<h2>¡Tus números están apartados!</h2>
				<p>Guarda el código de tu orden. La reserva vence el <strong>${escapeHtml(formatDate(reservation.expiresAt))}</strong>.</p>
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
			detailSection.scrollIntoView({ behavior: 'smooth', block: 'start' });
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
	result.textContent = 'Consultando el estado con Turifa…';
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
	document.querySelector('#login-error').textContent = '';
	try {
		const user = await api('/api/auth/me');
		if (!user.roles?.includes('ADMIN')) {
			document.querySelector('#login-error').textContent = 'Esta cuenta no tiene permisos de administrador.';
			return;
		}
		document.querySelector('#admin-name').textContent = user.fullName;
		document.querySelector('#admin-name').hidden = false;
		document.querySelector('#logout-button').hidden = false;
		loginPanel.hidden = true;
		adminPanel.hidden = false;
		await loadAdminRaffles();
	} catch {
		document.querySelector('#admin-name').hidden = true;
		document.querySelector('#logout-button').hidden = true;
	}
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
		if (adminPanel.hidden && !error.textContent) error.textContent = 'No se pudo confirmar la sesión de administrador.';
	} catch (loginError) {
		error.textContent = loginError.message;
	} finally {
		submitButton.disabled = false;
	}
}

async function handleLogout() {
	try {
		await api('/api/auth/logout', { method: 'POST', headers: await csrfHeaders() });
		document.querySelector('#admin-name').hidden = true;
		document.querySelector('#logout-button').hidden = true;
		loginPanel.hidden = false;
		adminPanel.hidden = true;
		showToast('Sesión cerrada.');
	} catch (error) {
		showToast(error.message, true);
	}
}

async function loadAdminRaffles() {
	const list = document.querySelector('#admin-raffle-list');
	list.innerHTML = '<div class="loading-card"><span class="spinner"></span> Cargando sorteos…</div>';
	try {
		const raffles = await api('/api/admin/raffles');
		list.innerHTML = raffles.length ? raffles.map(raffle => `
			<article class="admin-raffle-row">
				<div><h3>${escapeHtml(raffle.name)}</h3><small>${escapeHtml(raffle.currency)} ${escapeHtml(raffle.ticketPrice)} por número · ${Number(raffle.ticketStartNumber)}–${Number(raffle.ticketEndNumber)}</small></div>
				<div><span class="status-badge status-${escapeHtml(raffle.status)}">${escapeHtml(statusNames[raffle.status] || raffle.status)}</span></div>
				<div><small>${escapeHtml(raffle.salesEndAt ? `Cierra ${formatDate(raffle.salesEndAt)}` : 'Sin fecha de cierre')}</small></div>
				<div class="row-actions">
					<button type="button" data-edit="${Number(raffle.id)}">Editar</button>
					${raffle.status !== 'COMPLETED' && raffle.status !== 'CANCELLED' ? `<button class="danger" type="button" data-cancel="${Number(raffle.id)}">Cancelar</button>` : ''}
				</div>
			</article>`).join('') : '<div class="empty-state">Aún no has creado sorteos. Crea el primero para publicarlo.</div>';
		list.querySelectorAll('[data-edit]').forEach(button => {
			button.addEventListener('click', () => editRaffle(Number(button.dataset.edit)));
		});
		list.querySelectorAll('[data-cancel]').forEach(button => {
			button.addEventListener('click', () => cancelRaffle(Number(button.dataset.cancel)));
		});
	} catch (error) {
		list.innerHTML = `<div class="empty-state">No pudimos cargar los sorteos: ${escapeHtml(error.message)}</div>`;
	}
}

async function showAdminOrders() {
	if (!raffleFormCard.hidden
			&& !window.confirm('El formulario del sorteo está abierto. ¿Quieres continuar y ocultarlo?')) {
		return;
	}
	returnToRaffleForm = !raffleFormCard.hidden;
	raffleFormCard.hidden = true;
	document.querySelector('#raffle-toolbar').hidden = true;
	document.querySelector('#admin-raffle-list').hidden = true;
	document.querySelector('#admin-orders-view').hidden = false;
	ordersPage = 0;
	await loadAdminOrders();
}

async function loadAdminOrders(page = ordersPage) {
	ordersPage = page;
	const tableWrap = document.querySelector('#orders-table-wrap');
	const status = document.querySelector('#orders-status-filter').value;
	const parameters = new URLSearchParams({ page: String(ordersPage), size: '25' });
	if (status) parameters.set('status', status);
	tableWrap.innerHTML = '<div class="loading-card"><span class="spinner"></span> Cargando reservas…</div>';
	try {
		const result = await api(`/api/admin/orders?${parameters.toString()}`);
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
	document.querySelector('#raffle-toolbar').hidden = false;
	document.querySelector('#admin-raffle-list').hidden = false;
	if (returnToRaffleForm) raffleFormCard.hidden = false;
	returnToRaffleForm = false;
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
	form.reset();
	form.elements.id.value = raffle?.id || '';
	form.elements.name.value = raffle?.name || '';
	form.elements.description.value = raffle?.description || '';
	form.elements.ticketStartNumber.value = raffle?.ticketStartNumber ?? 0;
	form.elements.ticketEndNumber.value = raffle?.ticketEndNumber ?? 99;
	form.elements.ticketPrice.value = raffle?.ticketPrice ?? '';
	form.elements.currency.value = raffle?.currency || 'COP';
	form.elements.maxTicketsPerOrder.value = raffle?.maxTicketsPerOrder ?? 5;
	form.elements.reservationMinutes.value = raffle?.reservationMinutes ?? 15;
	form.elements.sellerCommissionPercent.value = raffle?.sellerCommissionPercent ?? 0;
	form.elements.status.value = raffle?.status || 'DRAFT';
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
		showRaffleForm(await api(`/api/admin/raffles/${raffleId}`));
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
		reservationMinutes: Number(values.get('reservationMinutes')),
		sellerCommissionPercent: Number(values.get('sellerCommissionPercent')),
		currency: String(values.get('currency')).toUpperCase(),
		salesStartAt: toOffsetDateTime(values.get('salesStartAt')),
		salesEndAt: toOffsetDateTime(values.get('salesEndAt')),
		drawAt: toOffsetDateTime(values.get('drawAt')),
		status: values.get('status')
	};
	const submitButton = form.querySelector('button[type="submit"]');
	submitButton.disabled = true;
	try {
		await api(raffleId ? `/api/admin/raffles/${raffleId}` : '/api/admin/raffles', {
			method: raffleId ? 'PUT' : 'POST',
			headers: await csrfHeaders(),
			body: JSON.stringify(payload)
		});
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
		await api(`/api/admin/raffles/${raffleId}`, { method: 'DELETE', headers: await csrfHeaders() });
		await loadAdminRaffles();
		await loadRaffles();
		showToast('Sorteo cancelado.');
	} catch (error) {
		showToast(error.message, true);
	}
}

function showView() {
	const isAdmin = window.location.hash === '#admin';
	document.querySelector('#home-view').hidden = isAdmin;
	document.querySelector('#admin-view').hidden = !isAdmin;
	document.querySelectorAll('[data-nav]').forEach(link => {
		link.classList.toggle('active', link.dataset.nav === (isAdmin ? 'admin' : 'home'));
	});
	if (isAdmin) showAdminView();
}

document.querySelector('#login-form').addEventListener('submit', handleLogin);
document.querySelector('#logout-button').addEventListener('click', handleLogout);
document.querySelector('#raffle-form').addEventListener('submit', saveRaffle);
document.querySelector('#orders-view-button').addEventListener('click', showAdminOrders);
document.querySelector('#orders-status-filter').addEventListener('change', () => loadAdminOrders(0));
document.querySelector('#orders-refresh-button').addEventListener('click', () => loadAdminOrders());
document.querySelector('#back-to-raffles-button').addEventListener('click', showAdminRaffles);
document.querySelector('#new-raffle-button').addEventListener('click', () => showRaffleForm());
document.querySelector('#discard-raffle-button').addEventListener('click', () => { raffleFormCard.hidden = true; });
document.querySelector('#cancel-edit-button').addEventListener('click', () => { raffleFormCard.hidden = true; });
document.querySelector('#back-to-raffles').addEventListener('click', () => {
	detailSection.hidden = true;
	document.querySelector('#raffles').scrollIntoView({ behavior: 'smooth', block: 'start' });
});
window.addEventListener('hashchange', showView);

loadRaffles();
showView();
