BEGIN;

CREATE TABLE IF NOT EXISTS turifa.purchase_receipt_notifications (
	notification_id bigserial PRIMARY KEY,
	order_id bigint NOT NULL REFERENCES turifa.orders(order_id),
	channel varchar(20) NOT NULL,
	status varchar(20) NOT NULL DEFAULT 'PENDING',
	attempt_count integer NOT NULL DEFAULT 0,
	next_attempt_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
	last_attempt_at timestamptz,
	sent_at timestamptz,
	last_error varchar(1000),
	created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
	updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
	CONSTRAINT purchase_receipt_notifications_channel_check
		CHECK (channel IN ('EMAIL', 'WHATSAPP')),
	CONSTRAINT purchase_receipt_notifications_status_check
		CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'FAILED')),
	CONSTRAINT purchase_receipt_notifications_attempt_count_check
		CHECK (attempt_count >= 0),
	CONSTRAINT purchase_receipt_notifications_order_channel_unique
		UNIQUE (order_id, channel)
);

CREATE INDEX IF NOT EXISTS purchase_receipt_notifications_pending_idx
	ON turifa.purchase_receipt_notifications (next_attempt_at, notification_id)
	WHERE status IN ('PENDING', 'PROCESSING');

COMMIT;
