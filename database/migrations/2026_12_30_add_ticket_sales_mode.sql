BEGIN;

ALTER TABLE turifa.raffles
	ADD COLUMN IF NOT EXISTS ticket_sales_mode varchar(20) NOT NULL DEFAULT 'BOTH';

DO $$
BEGIN
	IF NOT EXISTS (
		SELECT 1
		FROM pg_constraint
		WHERE conname = 'ck_raffle_ticket_sales_mode'
			AND conrelid = 'turifa.raffles'::regclass
	) THEN
		ALTER TABLE turifa.raffles
			ADD CONSTRAINT ck_raffle_ticket_sales_mode
			CHECK (ticket_sales_mode IN ('BOTH', 'PACKAGES', 'INDIVIDUAL'));
	END IF;
END;
$$;

COMMIT;
