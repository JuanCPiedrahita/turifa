BEGIN;

ALTER TABLE turifa.raffles
	ADD COLUMN IF NOT EXISTS minimum_tickets_per_order integer NOT NULL DEFAULT 1;

DO $$
BEGIN
	IF NOT EXISTS (
		SELECT 1
		FROM pg_constraint
		WHERE conname = 'ck_raffle_minimum_tickets'
			AND conrelid = 'turifa.raffles'::regclass
	) THEN
		ALTER TABLE turifa.raffles
			ADD CONSTRAINT ck_raffle_minimum_tickets
			CHECK (minimum_tickets_per_order > 0);
	END IF;
END;
$$;

COMMIT;
